package com.android.launcher3.mx.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi

/**
 * AGSL for the liquid glass look. Both shaders describe the glass as a rounded rectangle signed
 * distance field, so the same geometry drives edge refraction and the specular rim.
 */
@RequiresApi(33)
internal object MxGlassShaders {

    private const val SDF = """
        float sdRoundRect(float2 p, float2 center, float2 extent, float r) {
            float2 q = abs(p - center) - extent + r;
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
        }
        float2 sdNormal(float2 p, float2 center, float2 extent, float r) {
            float2 e = float2(1.0, 0.0);
            float2 g = float2(
                sdRoundRect(p + e.xy, center, extent, r) - sdRoundRect(p - e.xy, center, extent, r),
                sdRoundRect(p + e.yx, center, extent, r) - sdRoundRect(p - e.yx, center, extent, r));
            float len = length(g);
            return len > 0.0 ? g / len : float2(0.0);
        }
    """

    /**
     * Bends the (already blurred) backdrop near the glass edge, like the thick rim of a lens, with
     * a slight per-channel spread. [rect] is in the coordinates of the content being filtered.
     */
    private const val REFRACTION = SDF + """
        uniform shader content;
        uniform float4 rect;      // left, top, right, bottom
        uniform float radius;
        uniform float bezel;      // width of the bending band, px
        uniform float strength;   // max displacement at the edge, px
        uniform float dispersion; // extra displacement for red/blue, px

        half4 main(float2 p) {
            float2 center = (rect.xy + rect.zw) * 0.5;
            float2 extent = (rect.zw - rect.xy) * 0.5;
            float inside = -sdRoundRect(p, center, extent, radius);
            if (inside <= 0.0 || inside >= bezel) {
                return content.eval(p);
            }
            float2 n = sdNormal(p, center, extent, radius);
            float t = 1.0 - inside / bezel;
            float k = t * t;
            float2 dir = -n * k;
            half4 g = content.eval(p + dir * strength);
            half r = content.eval(p + dir * (strength + dispersion)).r;
            half b = content.eval(p + dir * max(strength - dispersion, 0.0)).b;
            return half4(r, g.g, b, g.a);
        }
    """

    /**
     * Specular rim drawn over the glass: bright where the edge faces the light (top-left), a faint
     * bounce on the opposite edge, and a thin constant line. Outputs premultiplied white.
     */
    private const val RIM = SDF + """
        uniform float4 rect;
        uniform float radius;
        uniform float width;      // rim falloff, px
        uniform float intensity;  // 0..1

        half4 main(float2 p) {
            float2 center = (rect.xy + rect.zw) * 0.5;
            float2 extent = (rect.zw - rect.xy) * 0.5;
            float inside = -sdRoundRect(p, center, extent, radius);
            if (inside < 0.0) {
                return half4(0.0);
            }
            float2 n = sdNormal(p, center, extent, radius);
            float2 light = normalize(float2(-0.55, -0.85));
            float spec = pow(max(dot(n, light), 0.0), 2.0);
            float bounce = pow(max(dot(n, -light), 0.0), 3.0);
            float edge = 1.0 - smoothstep(0.0, width, inside);
            float line = 1.0 - smoothstep(0.0, 1.5, inside);
            float a = (edge * (0.65 * spec + 0.25 * bounce) + 0.18 * line) * intensity;
            return half4(a, a, a, a);
        }
    """

    fun refraction(): RuntimeShader = RuntimeShader(REFRACTION)

    fun rim(): RuntimeShader = RuntimeShader(RIM)

    /** Sets the glass rectangle on either shader. */
    fun RuntimeShader.setGlassRect(
        left: Float, top: Float, right: Float, bottom: Float, cornerRadius: Float,
    ) {
        setFloatUniform("rect", left, top, right, bottom)
        setFloatUniform("radius", cornerRadius)
    }

    /** Blur followed by edge refraction of the blurred result. */
    fun refractedBlur(blur: RenderEffect, refraction: RuntimeShader): RenderEffect =
        RenderEffect.createChainEffect(
            RenderEffect.createRuntimeShaderEffect(refraction, "content"),
            blur,
        )
}
