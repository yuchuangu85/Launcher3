package com.android.launcher3.mx.effects

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

/** Resamples a live page layer as one continuous surface, without changing any child views. */
internal class MxPageSurfaceRenderer private constructor(private val shader: RuntimeShader) {
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun render(
        effect: MxPageEffect, progress: Float, width: Float, height: Float, stride: Float,
    ): RenderEffect? {
        if (!effect.usesSurfaceProjection) return null
        val frame = MxPageTransforms.cylinderFrame(progress) ?: return null
        if (!(width > 0f && height > 0f && stride > 0f)) return null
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
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
            return try {
                MxPageSurfaceRenderer(RuntimeShader(SHADER))
            } catch (e: IllegalArgumentException) {
                Log.w("MxPageSurfaceRenderer", "Page surface shader is unavailable", e)
                null
            }
        }

        private const val SHADER = """
            uniform shader pageLayer;
            uniform float4 viewport; // width, height, stride, signed page progress
            uniform float4 surface;  // bend, half-angle, camera depth, projected maximum X
            uniform float pageBoundary;
            uniform float spherical;
            uniform float4 sphereLens; // pixel radii, projected limb, latitude limit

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
                if (spherical > 0.5) {
                    // The near intersection gives the longitude and latitude on the sphere.
                    float2 projected = delta / sphereLens.xy * sphereLens.z;
                    float disc = 1.0 - (1.0 + 2.0 * surface.z) * dot(projected, projected);
                    if (disc < 0.0) return half4(0.0);
                    float2 tangent = projected / (1.0 + sqrt(disc));
                    float t2 = dot(tangent, tangent);
                    float3 normal = float3(2.0 * tangent, 1.0 - t2) / (1.0 + t2);
                    angle = atan(normal.x, max(normal.z, 0.000001));
                    float latitude = asin(clamp(normal.y, -1.0, 1.0));
                    sourceY = viewport.y * (0.5 + latitude / (2.0 * sphereLens.w));
                    away = 1.0 - normal.z;
                } else {
                    if (viewport.w > 0.0 ? nx >= pageBoundary : nx < pageBoundary) return half4(0.0);
                    // Invert the cylinder front arc using t = tan(angle / 2).
                    float projectedX = nx * surface.w;
                    float root = sqrt(max(0.0, 1.0 - (1.0 + 2.0 * surface.z) * projectedX * projectedX));
                    float tangent = projectedX / (1.0 + root);
                    angle = 2.0 * atan(tangent);
                    away = 2.0 * tangent * tangent / (1.0 + tangent * tangent);
                    float cameraScale = 1.0 + surface.z * away;
                    sourceY = middle.y + delta.y * cameraScale;
                }
                float facing = 1.0 - away;
                float slotX = viewport.z * (0.5 + viewport.w + angle / (2.0 * surface.y));
                if (slotX < 0.0 || slotX >= viewport.z || sourceY < 0.0 || sourceY >= viewport.y) {
                    return half4(0.0);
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
                return ink + wall * (1.0 - ink.a);
            }
        """
    }
}
