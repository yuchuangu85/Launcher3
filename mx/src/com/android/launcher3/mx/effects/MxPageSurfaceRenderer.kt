package com.android.launcher3.mx.effects

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.android.launcher3.mx.effects.MxPageTransforms.BLINDS_MAX_SLATS
import kotlin.math.cos

/** Resamples a live page layer as one continuous surface, without changing any child views. */
internal class MxPageSurfaceRenderer private constructor() {
    private val roundShader by lazy { compileShader(SHADER, "Round surface") }
    private val curlShader by lazy { compileShader(PAPER_CURL_SHADER, "Paper curl") }
    private val blindsShader by lazy { compileShader(BLINDS_SHADER, "Venetian blinds") }
    private val slatFacings = FloatArray(BLINDS_MAX_SLATS)
    private val slatEnds = FloatArray(BLINDS_MAX_SLATS)

    fun supports(effect: MxPageEffect): Boolean = when (effect) {
        MxPageEffect.PAPER_CURL -> curlShader != null
        MxPageEffect.BLINDS -> blindsShader != null
        MxPageEffect.CYLINDER, MxPageEffect.SPHERE -> roundShader != null
        else -> true
    }

    private fun compileShader(source: String, name: String): RuntimeShader? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return try {
            RuntimeShader(source)
        } catch (e: IllegalArgumentException) {
            Log.w("MxPageSurfaceRenderer", "$name shader is unavailable", e)
            null
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun render(
        effect: MxPageEffect, progress: Float, width: Float, height: Float, stride: Float,
        blindsEnds: FloatArray? = null,
    ): RenderEffect? {
        if (!effect.usesSurfaceProjection || !(width > 0f && height > 0f && stride > 0f)) return null
        if (effect == MxPageEffect.BLINDS) {
            if (!MxPageTransforms.isSurfaceActive(effect, progress)) return null
            val shader = blindsShader ?: return null
            val ends = blindsEnds ?: return null
            for (slat in ends.indices) {
                val turn = MxPageTransforms.blindsSlatProgress(progress, slat, ends.size)
                slatFacings[slat] = cos(Math.PI * turn).toFloat()
            }
            // Unused slots have zero width and are never sampled.
            slatEnds.fill(width, fromIndex = ends.size)
            ends.copyInto(slatEnds)
            shader.setFloatUniform("viewport", width, height, progress)
            shader.setFloatUniform("facings", slatFacings)
            shader.setFloatUniform("ends", slatEnds)
            return RenderEffect.createRuntimeShaderEffect(shader, "pageLayer")
        }
        if (effect == MxPageEffect.PAPER_CURL) {
            val frame = MxPageTransforms.paperCurlFrame(progress) ?: return null
            val shader = curlShader ?: return null
            shader.setFloatUniform("viewport", width, height, progress)
            shader.setFloatUniform("curl", frame.hinge, frame.radius, frame.skew, frame.strength)
            return RenderEffect.createRuntimeShaderEffect(shader, "pageLayer")
        }
        val frame = MxPageTransforms.cylinderFrame(progress) ?: return null
        val shader = roundShader ?: return null
        shader.setFloatUniform("viewport", width, height, stride, progress)
        shader.setFloatUniform("pageBoundary", frame.pageBoundary)
        val spherical = effect == MxPageEffect.SPHERE
        shader.setFloatUniform("spherical", if (spherical) 1f else 0f)
        if (spherical) {
            val lens = MxPageTransforms.sphereLens(frame, width, height, stride)
            shader.setFloatUniform("sphereLens", lens.radiusX, lens.radiusY,
                lens.edgeProjection, lens.latitudeLimit)
        }
        shader.setFloatUniform("surface", frame.bend, frame.halfAngle, frame.depth, frame.edgeProjection)
        return RenderEffect.createRuntimeShaderEffect(shader, "pageLayer")
    }

    companion object {
        fun createOrNull(): MxPageSurfaceRenderer? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                MxPageSurfaceRenderer()
            } else null
        }

        private val BLINDS_SHADER = """
            uniform shader pageLayer;
            uniform float3 viewport; // width, height, signed page progress
            uniform float facings[$BLINDS_MAX_SLATS];
            uniform float ends[$BLINDS_MAX_SLATS];

            half4 drawSlat(float2 dest, float start, float end, float facing) {
                float span = abs(facing);
                if (span < 0.0001 || (facing > 0.0) != (viewport.z > 0.0)) return half4(0.0);
                if (span >= 1.0) return pageLayer.eval(dest);

                // Undo perspective around the strip center. The depth is bounded so a strip
                // never projects into its neighbors, and vanishes when it lies flat.
                float halfWidth = 0.5 * (end - start);
                float centerX = start + halfWidth;
                float depth = 0.14 * (1.0 - span * span) * sign(facing);
                float px = (dest.x - centerX) / halfWidth;
                float divisor = span - depth * px;
                if (divisor <= 0.0) return half4(0.0);
                float sx = px / divisor;
                if (abs(sx) >= 1.0) return half4(0.0);
                float sy = dest.y + (dest.y - viewport.y * 0.5) * depth * sx;
                if (sy < 0.0 || sy >= viewport.y) return half4(0.0);

                half4 ink = pageLayer.eval(float2(centerX + halfWidth * sx, sy));
                half turn = half(1.0 - span);
                half panelAlpha = 0.24 * turn;
                half panelTone = half(0.32 - 0.14 * sx * sign(facing));
                half4 panel = half4(half3(panelTone * panelAlpha), panelAlpha);
                return half4(ink.rgb * (1.0 - 0.24 * turn), ink.a) + panel * (1.0 - ink.a);
            }

            float3 findSlat(float x) {
                // AGSL requires constant uniform-array indices.
                ${(0 until BLINDS_MAX_SLATS).joinToString("\n") {
                    val start = if (it == 0) "0.0" else "ends[${it - 1}]"
                    "if (x < ends[$it]) return float3($start, ends[$it], facings[$it]);"
                }}
                return float3(0.0);
            }

            half4 main(float2 dest) {
                if (dest.x < 0.0 || dest.y < 0.0 || dest.x >= viewport.x || dest.y >= viewport.y) {
                    return half4(0.0);
                }
                float3 slat = findSlat(dest.x);
                return drawSlat(dest, slat.x, slat.y, slat.z);
            }
        """

        private const val SHADER = """
            uniform shader pageLayer;
            uniform float4 viewport; // width, height, stride, signed page progress
            uniform float4 surface;  // bend, half-angle, camera depth, projected maximum X
            uniform float pageBoundary;
            uniform float spherical;
            uniform float4 sphereLens; // pixel radii, projected limb, latitude limit

            half4 sampleRear(float angleFromBack, float sourceY) {
                if (abs(angleFromBack) > surface.y) return half4(0.0);

                // The back arc traverses the same two pages in the opposite screen direction.
                float slotX = viewport.z * (0.5 + viewport.w - angleFromBack / (2.0 * surface.y));
                float sourceX = slotX + (viewport.x - viewport.z) * 0.5;
                if (sourceX < 0.0 || sourceX >= viewport.x || sourceY < 0.0 || sourceY >= viewport.y) {
                    return half4(0.0);
                }
                half4 ink = pageLayer.eval(float2(sourceX, sourceY));
                half luminance = dot(ink.rgb, half3(0.2126, 0.7152, 0.0722));
                ink.rgb = mix(ink.rgb, half3(luminance), 0.42);
                return ink * half(0.20 * surface.x * surface.x);
            }

            half4 cylinderRear(float projectedX, float root, float2 delta, float2 middle) {
                // Use cot(theta/2) for the far root so the ray through the center stays finite.
                float cotHalf = (1.0 + 2.0 * surface.z) * projectedX / (1.0 + root);
                float away = 2.0 / (1.0 + cotHalf * cotHalf);
                return sampleRear(2.0 * atan(cotHalf), middle.y + delta.y * (1.0 + surface.z * away));
            }

            half4 sphereRear(float2 projected, float root) {
                // Use stereographic coordinates measured from the rear pole for the far root.
                float2 cotHalf = (1.0 + 2.0 * surface.z) * projected / (1.0 + root);
                float c2 = dot(cotHalf, cotHalf);
                if (c2 >= 1.0) return half4(0.0);
                float longitude = atan(2.0 * cotHalf.x, 1.0 - c2);
                float latitude = asin(clamp(2.0 * cotHalf.y / (1.0 + c2), -1.0, 1.0));
                return sampleRear(longitude, viewport.y * (0.5 + latitude / (2.0 * sphereLens.w)));
            }

            half4 main(float2 dest) {
                float2 middle = viewport.xy * 0.5;
                float2 delta = dest - middle;
                // Stride includes the page gap. In the flat limit, sourceX = dest.x + scroll.
                float nx = 2.0 * delta.x / viewport.z;
                if (abs(nx) > 1.0) {
                    return half4(0.0);
                }

                float angle;
                float sourceY;
                float away;
                half4 rear = half4(0.0);
                if (spherical > 0.5) {
                    // The near intersection gives the longitude and latitude on the sphere.
                    float2 projected = delta / sphereLens.xy * sphereLens.z;
                    float disc = 1.0 - (1.0 + 2.0 * surface.z) * dot(projected, projected);
                    if (disc < 0.0) return half4(0.0);
                    float root = sqrt(disc);
                    rear = sphereRear(projected, root);
                    float2 tangent = projected / (1.0 + root);
                    float t2 = dot(tangent, tangent);
                    float3 normal = float3(2.0 * tangent, 1.0 - t2) / (1.0 + t2);
                    angle = atan(normal.x, max(normal.z, 0.000001));
                    float latitude = asin(clamp(normal.y, -1.0, 1.0));
                    sourceY = viewport.y * (0.5 + latitude / (2.0 * sphereLens.w));
                    away = 1.0 - normal.z;
                } else {
                    float projectedX = nx * surface.w;
                    float root = sqrt(max(0.0, 1.0 - (1.0 + 2.0 * surface.z) * projectedX * projectedX));
                    rear = cylinderRear(projectedX, root, delta, middle);
                    if (viewport.w > 0.0 ? nx >= pageBoundary : nx < pageBoundary) return rear;
                    // Invert the cylinder front arc using t = tan(angle / 2).
                    float tangent = projectedX / (1.0 + root);
                    angle = 2.0 * atan(tangent);
                    away = 2.0 * tangent * tangent / (1.0 + tangent * tangent);
                    float cameraScale = 1.0 + surface.z * away;
                    sourceY = middle.y + delta.y * cameraScale;
                }
                float facing = 1.0 - away;
                float slotX = viewport.z * (0.5 + viewport.w + angle / (2.0 * surface.y));
                if (slotX < 0.0 || slotX >= viewport.z || sourceY < 0.0 || sourceY >= viewport.y) {
                    return rear;
                }

                float sourceX = slotX + (viewport.x - viewport.z) * 0.5;
                half4 ink = half4(0.0);
                if (sourceX >= 0.0 && sourceX < viewport.x) {
                    ink = pageLayer.eval(float2(sourceX, sourceY));
                }
                half shade = half(1.0 - 0.48 * surface.x * away);
                ink.rgb *= shade;

                // A restrained wall and top/bottom edges make the projected curvature visible
                // through the transparent gaps between icons, including on sparsely filled pages.
                float edge = min(sourceY, viewport.y - sourceY);
                half rim = half((1.0 - smoothstep(0.0, 2.0, edge)) * surface.x * 0.28);
                half wallAlpha = half(surface.x * (0.20 + 0.07 * away));
                half tone = half(mix(0.06, 0.78, facing));
                half4 wall = half4(half3(tone * wallAlpha), wallAlpha);
                wall = half4(half3(rim), rim) + wall * (1.0 - rim);
                half4 front = ink + wall * (1.0 - ink.a);
                return front + rear * (1.0 - front.a);
            }
        """

        private const val PAPER_CURL_SHADER = """
            uniform shader pageLayer;
            uniform float3 viewport; // width, height, signed page progress
            uniform float4 curl; // hinge, radius and skew in page widths; strength

            half4 main(float2 dest) {
                if (dest.x < 0.0 || dest.y < 0.0 || dest.x >= viewport.x || dest.y >= viewport.y) {
                    return half4(0.0);
                }
                const float halfPi = 1.5707963;
                const float pi = 3.1415927;
                float fold = curl.x + curl.z * (0.5 - dest.y / viewport.y);
                float radius = max(curl.y, 0.000001);
                float q = dest.x / viewport.x - fold;
                float maxAngle = min((1.0 - fold) / radius, pi);
                float edge = radius * sin(min(maxAngle, halfPi));

                // The right page is underneath the sheet. Both layers use the same edge.
                if (viewport.z < 0.0) {
                    if (q <= edge) return half4(0.0);
                    float shadowDistance = (q - edge) / radius;
                    half shadow = half(0.33 * curl.w * (1.0 - smoothstep(0.0, 0.66, shadowDistance)));
                    half4 ink = pageLayer.eval(dest);
                    return half4(ink.rgb * (1.0 - shadow), ink.a + shadow * (1.0 - ink.a));
                }
                if (q <= 0.0) return pageLayer.eval(dest);
                if (q > edge) return half4(0.0);

                // Invert the visible cylindrical arc. The returning side occludes the front.
                float frontAngle = asin(clamp(q / radius, 0.0, 1.0));
                float backAngle = pi - frontAngle;
                bool back = backAngle <= maxAngle;
                float angle = back ? backAngle : frontAngle;
                float src = min((fold + radius * angle) * viewport.x, viewport.x - 0.5);
                half4 ink = pageLayer.eval(float2(src, dest.y));
                half curve = half(sin(frontAngle));
                if (back) {
                    half light = 0.70 + 0.21 * (1.0 - curve);
                    half print = dot(ink.rgb, half3(0.2126, 0.7152, 0.0722));
                    half grain = 0.14 * max(0.0, ink.a - print);
                    half alpha = half(min(1.0, 2.0 * curl.w));
                    half3 paper = half3(1.0, 0.97, 0.90) * (light - grain);
                    return half4(paper * alpha, alpha);
                }
                half paperAlpha = half(0.56 * curl.w) * curve;
                half4 paper = half4(half3(0.89, 0.86, 0.80) * paperAlpha, paperAlpha);
                return half4(ink.rgb * (1.0 - 0.24 * curve), ink.a) + paper * (1.0 - ink.a);
            }
        """
    }
}
