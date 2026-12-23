package com.android.launcher3.mx.effects

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Shared contract rendered identically on the DragLayer overlay and inside settings previews. */
internal interface MxRemovalAnimation {
    val durationMs: Long
    /** Optional normalized progress [0..1] when an explosion haptic should fire. */
    val burstTriggerFraction: Float?
        get() = null

    fun computeBounds(out: Rect)
    fun draw(canvas: Canvas, progress: Float)
}

internal object MxRemovalRenderers {
    const val SAMPLE_SIZE = 64
    private const val MIN_EFFECT_ICON_DP = 62f

    fun create(
        effect: MxRemovalEffect,
        bitmap: Bitmap,
        area: RectF,
        viewportWidth: Float,
        viewportHeight: Float,
        density: Float,
        seed: Long = Random.Default.nextLong(),
        fromTopDropTarget: Boolean = false,
    ): MxRemovalAnimation? {
        if (effect == MxRemovalEffect.NONE || area.isEmpty) return null
        val random = Random(seed)
        return when (effect) {
            MxRemovalEffect.NONE -> null
            MxRemovalEffect.DISSOLVE ->
                DissolveAnimation.create(bitmap, area, density, random)
            MxRemovalEffect.FIREWORK ->
                FireworkAnimation.create(
                    bitmap, area, viewportWidth, viewportHeight, density, random, fromTopDropTarget,
                )
            MxRemovalEffect.VORTEX ->
                VortexAnimation.create(
                    bitmap, expandedArea(area, viewportWidth, viewportHeight, density), density, random,
                )
            MxRemovalEffect.SHATTER ->
                ShatterAnimation.create(
                    bitmap, expandedArea(area, viewportWidth, viewportHeight, density),
                    viewportHeight, density, random,
                )
            MxRemovalEffect.STARDUST ->
                StardustAnimation.create(
                    bitmap, expandedArea(area, viewportWidth, viewportHeight, density),
                    viewportWidth, viewportHeight, density, random,
                )
        }
    }

    /**
     * When an icon was shrunk by the top drop-target animation before handing off to an effect,
     * restore a comfortable visual size centered around the drop point so the particles read well.
     */
    private fun expandedArea(
        area: RectF,
        viewportWidth: Float,
        viewportHeight: Float,
        density: Float,
    ): RectF {
        val minSize = min(MIN_EFFECT_ICON_DP * density, min(viewportWidth, viewportHeight) * 0.45f)
        if (area.width() >= minSize * 0.85f && area.height() >= minSize * 0.85f) {
            return RectF(area)
        }
        val size = max(max(area.width(), area.height()), minSize)
        val half = size / 2f
        val topPad = min(half + 16f * density, viewportHeight * 0.5f)
        val cx = area.centerX().coerceIn(half, (viewportWidth - half).coerceAtLeast(half))
        val cy = area.centerY().coerceIn(topPad, (viewportHeight - half).coerceAtLeast(topPad))
        return RectF(cx - half, cy - half, cx + half, cy + half)
    }

    /** Extracts 3-5 vibrant, luminous firework colors representative of the icon's palette. */
    internal fun extractVibrantPalette(bitmap: Bitmap): IntArray {
        val bucketWeight = FloatArray(12)
        val bucketBestColor = IntArray(12)
        val bucketBestScore = FloatArray(12) { -1f }
        var neutralCount = 0
        var neutralSumLuma = 0f

        val w = bitmap.width
        val h = bitmap.height
        val step = max(1, min(w, h) / 32)
        for (y in 0 until h step step) {
            for (x in 0 until w step step) {
                val pixel = bitmap.getPixel(x, y)
                val alpha = pixel ushr 24
                if (alpha < 140) continue
                val r = ((pixel ushr 16) and 0xFF) / 255f
                val g = ((pixel ushr 8) and 0xFF) / 255f
                val b = (pixel and 0xFF) / 255f
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val delta = maxC - minC
                val sat = if (maxC <= 0.0001f) 0f else delta / maxC

                if (delta < 0.08f || sat < 0.16f) {
                    neutralCount++
                    neutralSumLuma += maxC
                    continue
                }

                val hue = when {
                    maxC == r -> 60f * (((g - b) / delta) % 6f)
                    maxC == g -> 60f * (((b - r) / delta) + 2f)
                    else -> 60f * (((r - g) / delta) + 4f)
                }.let { if (it < 0f) it + 360f else it }

                val bucket = ((hue / 30f).toInt() % 12 + 12) % 12
                val vividness = sat * (0.4f + 0.6f * maxC)
                bucketWeight[bucket] += 0.35f + vividness
                if (vividness > bucketBestScore[bucket]) {
                    bucketBestScore[bucket] = vividness
                    bucketBestColor[bucket] = pixel
                }
            }
        }

        val ranked = (0 until 12)
            .filter { bucketWeight[it] > 0f }
            .sortedByDescending { bucketWeight[it] }

        val colors = ArrayList<Int>(5)
        val chosenBuckets = ArrayList<Int>(4)
        for (bucket in ranked) {
            if (colors.size >= 3) break
            // Prefer hues separated by at least one 30-degree sector for a richer bloom.
            val tooClose = chosenBuckets.any { prev ->
                val dist = abs(prev - bucket)
                min(dist, 12 - dist) < 2
            }
            if (tooClose && colors.isNotEmpty() && ranked.size > 3) continue
            chosenBuckets.add(bucket)
            colors.add(MxFireworkMath.enhanceFireworkColor(bucketBestColor[bucket]))
        }

        // Fill secondary accent from remaining icon buckets if only 1 hue was picked.
        if (colors.size == 1 && ranked.size >= 2) {
            colors.add(MxFireworkMath.enhanceFireworkColor(bucketBestColor[ranked[1]]))
        }

        if (colors.isEmpty()) {
            val avgLuma = if (neutralCount > 0) neutralSumLuma / neutralCount else 0.5f
            return if (avgLuma < 0.4f) {
                intArrayOf(0xFFFFD166.toInt(), 0xFFFF9F68.toInt(), 0xFF8BE9FD.toInt())
            } else {
                intArrayOf(0xFF7CE8FF.toInt(), 0xFFFFD166.toInt(), 0xFFFF8FA3.toInt())
            }
        }

        // Add a warm champagne-gold highlight accent so every firework feels luminous & festive.
        if (colors.size < 4) {
            colors.add(0xFFFFE082.toInt())
        }
        return colors.toIntArray()
    }

    internal fun drawFourPointStar(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        paint: Paint,
    ) {
        if (radius <= 0.3f) return
        val arm = radius
        val diag = radius * 0.42f
        paint.strokeWidth = max(1f, radius * 0.24f)
        canvas.drawLine(cx - arm, cy, cx + arm, cy, paint)
        canvas.drawLine(cx, cy - arm, cx, cy + arm, paint)
        paint.strokeWidth = max(0.8f, radius * 0.16f)
        canvas.drawLine(cx - diag, cy - diag, cx + diag, cy + diag, paint)
        canvas.drawLine(cx - diag, cy + diag, cx + diag, cy - diag, paint)
    }
}

// ---------------------------------------------------------------------------
// 1. DISSOLVE (粒子消散 — original icon tile burst preserved)
// ---------------------------------------------------------------------------
private class DissolveAnimation(
    private val bitmap: Bitmap,
    private val area: RectF,
    private val fragments: List<Fragment>,
    density: Float,
) : MxRemovalAnimation {

    data class Fragment(
        val source: Rect,
        val x: Float,
        val y: Float,
        val travelX: Float,
        val travelY: Float,
        val spin: Float,
        val delay: Float,
    )

    override val durationMs: Long = 620L

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val destination = RectF()
    private val gravity = 24f * density
    private val halfWidth = area.width() * TILE_SIZE / MxRemovalRenderers.SAMPLE_SIZE / 2f
    private val halfHeight = area.height() * TILE_SIZE / MxRemovalRenderers.SAMPLE_SIZE / 2f
    private val expandedScale = max(
        1f,
        MIN_FRAGMENT_DP * density / max(1f, 2f * max(halfWidth, halfHeight)),
    )

    override fun computeBounds(out: Rect) {
        val margin = fragments.maxOf { hypot(it.travelX, it.travelY) } + gravity +
            max(halfWidth, halfHeight) * expandedScale * 2f
        RectF(area).apply { inset(-margin, -margin) }.roundOut(out)
    }

    override fun draw(canvas: Canvas, progress: Float) {
        val p = progress.coerceIn(0f, 1f)
        for (fragment in fragments) {
            val t = ((p - fragment.delay) / (1f - fragment.delay)).coerceIn(0f, 1f)
            val remaining = 1f - t
            val distance = 1f - remaining * remaining
            val x = area.left + fragment.x * area.width() + fragment.travelX * distance
            val y = area.top + fragment.y * area.height() + fragment.travelY * distance +
                gravity * t * t
            val opening = (t / 0.16f).coerceAtMost(1f)
            val fade = ((t - FADE_START) / (1f - FADE_START)).coerceIn(0f, 1f)
            val size = (1f + (expandedScale - 1f) * opening) * (1f - fade * 0.65f)
            val alpha = (255f * (1f - fade * fade)).roundToInt()
            if (alpha <= 1) continue
            paint.alpha = alpha
            destination.set(
                x - halfWidth * size,
                y - halfHeight * size,
                x + halfWidth * size,
                y + halfHeight * size,
            )
            val checkpoint = canvas.save()
            canvas.rotate(fragment.spin * t, x, y)
            canvas.drawBitmap(bitmap, fragment.source, destination, paint)
            canvas.restoreToCount(checkpoint)
        }
    }

    companion object {
        private const val TILE_SIZE = 8
        private const val MIN_FRAGMENT_DP = 4.5f
        private const val FADE_START = 0.46f

        fun create(
            bitmap: Bitmap,
            area: RectF,
            density: Float,
            random: Random,
        ): DissolveAnimation? {
            val spread = max(62f * density, max(area.width(), area.height()) * 0.95f)
            val sample = MxRemovalRenderers.SAMPLE_SIZE
            val fragments = buildList {
                for (y in 0 until sample step TILE_SIZE) {
                    for (x in 0 until sample step TILE_SIZE) {
                        if (bitmap.getPixel(x + TILE_SIZE / 2, y + TILE_SIZE / 2) ushr 24 < 24) {
                            continue
                        }
                        val centerX = (x + TILE_SIZE / 2f) / sample
                        val centerY = (y + TILE_SIZE / 2f) / sample
                        val dx = centerX - 0.5f
                        val dy = centerY - 0.5f
                        val length = hypot(dx, dy).coerceAtLeast(0.1f)
                        val distance = spread * (0.4f + random.nextFloat() * 0.9f)
                        add(
                            Fragment(
                                source = Rect(x, y, x + TILE_SIZE, y + TILE_SIZE),
                                x = centerX,
                                y = centerY,
                                travelX = dx / length * distance,
                                travelY = dy / length * distance - spread * 0.24f,
                                spin = (random.nextFloat() - 0.5f) * 240f,
                                delay = random.nextFloat() * 0.10f,
                            )
                        )
                    }
                }
            }
            return if (fragments.isEmpty()) null else DissolveAnimation(bitmap, area, fragments, density)
        }
    }
}

// ---------------------------------------------------------------------------
// 2. FIREWORK (烟花绽放 — launches skyward with spark tail & explodes in bloom)
// ---------------------------------------------------------------------------
private class FireworkAnimation(
    private val bitmap: Bitmap,
    private val iconArea: RectF,
    private val plan: MxFireworkMath.LaunchPlan,
    private val palette: IntArray,
    private val ignitionSparks: List<IgnitionSpark>,
    private val ascentEmbers: List<AscentEmber>,
    private val primaryRays: List<BurstRay>,
    private val pistilRays: List<BurstRay>,
    private val crackleStars: List<CrackleStar>,
    private val floatingEmbers: List<FloatingEmber>,
    private val density: Float,
    private val viewportWidth: Float,
    private val viewportHeight: Float,
) : MxRemovalAnimation {

    data class IgnitionSpark(
        val angle: Float,
        val distance: Float,
        val size: Float,
        val color: Int,
    )

    data class AscentEmber(
        val spawnS: Float,
        val driftX: Float,
        val fallY: Float,
        val size: Float,
        val life: Float,
        val phase: Float,
        val color: Int,
    )

    data class BurstRay(
        val cosA: Float,
        val sinA: Float,
        val maxDist: Float,
        val drag: Float,
        val gravity: Float,
        val trailSpan: Float,
        val width: Float,
        val life: Float,
        val twinklePhase: Float,
        val color: Int,
        val hotColor: Int,
    )

    data class CrackleStar(
        val x: Float,
        val y: Float,
        val startBt: Float,
        val life: Float,
        val fallY: Float,
        val radius: Float,
        val freq: Float,
        val phase: Float,
        val color: Int,
    )

    data class FloatingEmber(
        val x: Float,
        val y: Float,
        val driftX: Float,
        val fallY: Float,
        val size: Float,
        val phase: Float,
        val color: Int,
    )

    override val durationMs: Long = 1350L
    override val burstTriggerFraction: Float = MxFireworkMath.LAUNCH_END

    private val scale = (plan.burstRadius / (155f * density)).coerceIn(0.42f, 1.15f)
    private val recoilMax = min(8f * density * scale, iconArea.height() * 0.22f)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bitmapSrc = Rect(0, 0, bitmap.width, bitmap.height)
    private val iconDest = RectF()
    private val primaryColor = palette[0]
    private val secondaryColor = palette[min(1, palette.lastIndex)]
    private val primaryHot = MxFireworkMath.hotCoreColor(primaryColor, 0.72f)

    override fun computeBounds(out: Rect) {
        val margin = plan.burstRadius * 1.45f + 40f * density
        val minX = min(iconArea.left, min(plan.startX, plan.apexX) - margin)
        val maxX = max(iconArea.right, max(plan.startX, plan.apexX) + margin)
        val minY = min(iconArea.top, min(plan.startY, plan.apexY) - margin)
        val maxY = max(iconArea.bottom, max(plan.startY, plan.apexY) + margin)
        RectF(
            min(0f, minX),
            min(0f, minY),
            max(viewportWidth, maxX),
            max(viewportHeight, maxY),
        ).roundOut(out)
    }

    override fun draw(canvas: Canvas, progress: Float) {
        val p = progress.coerceIn(0f, 1f)
        val launchEnd = MxFireworkMath.LAUNCH_END

        // 1. Icon ignition & compression into launch orb (0.00 .. 0.14)
        if (p < 0.16f) {
            drawIgnition(canvas, p)
        }

        // 2. Ascent comet ribbon, shed embers, and glowing rocket shell (0.03 .. 0.42)
        if (p in 0.02f..0.43f) {
            drawAscent(canvas, p, launchEnd)
        }

        // 3. Peak explosion flash & expanding shockwave halo (0.32 .. 0.49)
        if (p in 0.32f..0.49f) {
            drawApexFlash(canvas, (p - 0.32f) / 0.17f)
        }

        // 4. Multi-layer firework bloom, trails, gravity fall & twinkle (0.34 .. 1.00)
        if (p >= launchEnd) {
            val bt = ((p - launchEnd) / (1f - launchEnd)).coerceIn(0f, 1f)
            drawBurst(canvas, bt)
        }
    }

    private fun drawIgnition(canvas: Canvas, p: Float) {
        val t = (p / MxFireworkMath.IGNITION_END).coerceIn(0f, 1f)
        val recoil = MxFireworkMath.launchRecoilOffset(p / MxFireworkMath.LAUNCH_END, recoilMax)
        val cx = plan.startX
        val cy = plan.startY + recoil

        if (t < 1f) {
            val shrink = 1f - 0.78f * (t * t)
            val halfW = iconArea.width() * 0.5f * shrink
            val halfH = iconArea.height() * 0.5f * shrink
            iconDest.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
            iconPaint.alpha = (255f * (1f - t * t * 0.9f)).roundToInt().coerceIn(0, 255)
            val checkpoint = canvas.save()
            canvas.rotate(18f * t * t, cx, cy)
            canvas.drawBitmap(bitmap, bitmapSrc, iconDest, iconPaint)
            canvas.restoreToCount(checkpoint)

            // Building incandescent flare as icon condenses into the shell.
            val flareT = sin(t * PI).toFloat()
            fillPaint.color = primaryColor
            fillPaint.alpha = (120f * flareT).roundToInt()
            canvas.drawCircle(cx, cy, max(halfW, halfH) * 1.15f + 6f * density * scale, fillPaint)
            fillPaint.color = 0xFFFFF7D6.toInt()
            fillPaint.alpha = (210f * flareT).roundToInt()
            canvas.drawCircle(cx, cy, max(halfW, halfH) * 0.52f + 3f * density * scale, fillPaint)
        }

        // Small puff of launch sparks at the original icon slot.
        val sparkT = (p / 0.16f).coerceIn(0f, 1f)
        val ease = 1f - (1f - sparkT) * (1f - sparkT)
        val sparkAlpha = (230f * (1f - sparkT)).roundToInt()
        if (sparkAlpha > 2) {
            for (spark in ignitionSparks) {
                val sx = cx + cos(spark.angle) * spark.distance * ease
                val sy = cy + sin(spark.angle) * spark.distance * ease + 8f * density * scale * sparkT * sparkT
                fillPaint.color = spark.color
                fillPaint.alpha = sparkAlpha
                canvas.drawCircle(sx, sy, spark.size * (1f - sparkT * 0.5f), fillPaint)
            }
        }
    }

    private fun drawAscent(canvas: Canvas, p: Float, launchEnd: Float) {
        val rawS = ((p - 0.03f) / (launchEnd - 0.03f)).coerceIn(0f, 1f)
        val fadeAfterBurst = if (p <= launchEnd) 1f else (1f - (p - launchEnd) / 0.09f).coerceIn(0f, 1f)
        if (fadeAfterBurst <= 0.01f) return

        val headU = MxFireworkMath.launchEase(rawS)
        val recoil = MxFireworkMath.launchRecoilOffset(rawS, recoilMax)

        // Tapered glowing comet ribbon along the exact Bezier trajectory behind headU.
        val tailLen = if (p <= launchEnd) 0.30f else 0.30f * fadeAfterBurst
        val startU = (headU - tailLen).coerceAtLeast(0f)
        val segments = 10
        if (headU > startU + 0.002f) {
            var prevX = MxFireworkMath.bezierX(plan, startU)
            var prevY = MxFireworkMath.bezierY(plan, startU) + recoil * (1f - startU)
            for (i in 1..segments) {
                val frac = i.toFloat() / segments
                val u = startU + (headU - startU) * frac
                val nx = MxFireworkMath.bezierX(plan, u)
                val ny = MxFireworkMath.bezierY(plan, u) + recoil * (1f - u)
                val weight = frac * frac

                // Outer colored glow trail
                strokePaint.color = primaryColor
                strokePaint.strokeWidth = (0.9f + 4.4f * weight) * density * scale
                strokePaint.alpha = (155f * weight * fadeAfterBurst).roundToInt().coerceIn(0, 255)
                canvas.drawLine(prevX, prevY, nx, ny, strokePaint)

                // Hot white-gold core streak
                strokePaint.color = 0xFFFFF4CC.toInt()
                strokePaint.strokeWidth = (0.4f + 2.0f * weight) * density * scale
                strokePaint.alpha = (245f * weight * fadeAfterBurst).roundToInt().coerceIn(0, 255)
                canvas.drawLine(prevX, prevY, nx, ny, strokePaint)

                prevX = nx
                prevY = ny
            }
        }

        // Trailing ember sparks shed during climb.
        val emberClock = (p - 0.03f) / (launchEnd - 0.03f)
        for (ember in ascentEmbers) {
            val age = (emberClock - ember.spawnS) / ember.life
            if (age <= 0f || age >= 1f) continue
            val u0 = MxFireworkMath.launchEase(ember.spawnS)
            val ex = MxFireworkMath.bezierX(plan, u0) + ember.driftX * age
            val ey = MxFireworkMath.bezierY(plan, u0) + ember.fallY * age * age
            val twinkle = 0.65f + 0.35f * sin(age * 24f + ember.phase)
            val alpha = (230f * (1f - age) * twinkle * fadeAfterBurst).roundToInt().coerceIn(0, 255)
            if (alpha <= 2) continue
            fillPaint.color = ember.color
            fillPaint.alpha = alpha
            canvas.drawCircle(ex, ey, ember.size * (1f - age * 0.45f), fillPaint)
        }

        // Bright rocket shell head while ascending.
        if (p <= launchEnd + 0.015f) {
            val headX = MxFireworkMath.bezierX(plan, headU)
            val headY = MxFireworkMath.bezierY(plan, headU) + recoil * (1f - headU)
            val headFade = if (p <= launchEnd) 1f else (1f - (p - launchEnd) / 0.015f).coerceIn(0f, 1f)
            fillPaint.color = primaryColor
            fillPaint.alpha = (115f * headFade).roundToInt()
            canvas.drawCircle(headX, headY, 9.5f * density * scale, fillPaint)
            fillPaint.color = primaryHot
            fillPaint.alpha = (195f * headFade).roundToInt()
            canvas.drawCircle(headX, headY, 5.2f * density * scale, fillPaint)
            fillPaint.color = Color.WHITE
            fillPaint.alpha = (255f * headFade).roundToInt()
            canvas.drawCircle(headX, headY, 2.8f * density * scale, fillPaint)
        }
    }

    private fun drawApexFlash(canvas: Canvas, t: Float) {
        val clamped = t.coerceIn(0f, 1f)
        val cx = plan.apexX
        val cy = plan.apexY

        // Rapid ignition peak at t = 0.18, smooth exponential cool-down.
        val intensity = if (clamped < 0.18f) {
            clamped / 0.18f
        } else {
            (1f - (clamped - 0.18f) / 0.82f).pow(1.8f)
        }

        // Soft luminous outer flash bloom
        val outerR = plan.burstRadius * (0.14f + 0.36f * clamped)
        fillPaint.color = primaryColor
        fillPaint.alpha = (95f * intensity).roundToInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, outerR, fillPaint)

        // Bright warm-white inner flash core
        val coreR = plan.burstRadius * (0.06f + 0.16f * clamped)
        fillPaint.color = 0xFFFFFAE6.toInt()
        fillPaint.alpha = (230f * intensity).roundToInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, coreR, fillPaint)

        // Crisp expanding shockwave halo ring
        val ringEase = 1f - (1f - clamped) * (1f - clamped)
        val ringR = plan.burstRadius * (0.06f + 0.42f * ringEase)
        strokePaint.color = primaryHot
        strokePaint.strokeWidth = (2.4f - 1.8f * clamped) * density * scale
        strokePaint.alpha = (165f * (1f - clamped) * (1f - clamped)).roundToInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, ringR, strokePaint)
    }

    private fun drawBurst(canvas: Canvas, bt: Float) {
        // Layer 1: Primary chrysanthemum rays with curved luminous tails + gravity droop
        drawRays(canvas, primaryRays, bt, outerGlowScale = 2.15f)

        // Layer 2: Inner pistil ring (double-bloom firework depth)
        drawRays(canvas, pistilRays, bt, outerGlowScale = 1.85f)

        // Layer 3: Secondary crackling 4-point star sparkles
        for (star in crackleStars) {
            val local = (bt - star.startBt) / star.life
            if (local <= 0f || local >= 1f) continue
            val envelope = sin(local * PI).toFloat()
            val strobe = 0.28f + 0.72f * abs(sin(local * star.freq + star.phase))
            val alpha = (245f * envelope * strobe).roundToInt().coerceIn(0, 255)
            if (alpha <= 4) continue
            val sx = star.x
            val sy = star.y + star.fallY * local * local
            val r = star.radius * (0.65f + 0.45f * strobe)

            strokePaint.color = star.color
            strokePaint.alpha = (alpha * 0.85f).roundToInt()
            MxRemovalRenderers.drawFourPointStar(canvas, sx, sy, r, strokePaint)

            fillPaint.color = Color.WHITE
            fillPaint.alpha = alpha
            canvas.drawCircle(sx, sy, max(0.9f, r * 0.28f), fillPaint)
        }

        // Layer 4: Delicate lingering embers
        if (bt > 0.15f) {
            val et = ((bt - 0.15f) / 0.85f).coerceIn(0f, 1f)
            for (ember in floatingEmbers) {
                val fade = (1f - et).pow(1.4f)
                val flicker = 0.55f + 0.45f * sin(et * 22f + ember.phase)
                val alpha = (185f * fade * flicker).roundToInt().coerceIn(0, 255)
                if (alpha <= 2) continue
                val ex = ember.x + ember.driftX * et
                val ey = ember.y + ember.fallY * et * et
                fillPaint.color = ember.color
                fillPaint.alpha = alpha
                canvas.drawCircle(ex, ey, ember.size * (0.5f + 0.5f * fade), fillPaint)
            }
        }
    }

    private fun drawRays(canvas: Canvas, rays: List<BurstRay>, bt: Float, outerGlowScale: Float) {
        val cx = plan.apexX
        val cy = plan.apexY
        for (ray in rays) {
            val u = bt / ray.life
            if (u <= 0f || u >= 1f) continue

            val fadeStart = 0.54f
            val fade = if (u < fadeStart) 1f else (1f - (u - fadeStart) / (1f - fadeStart)).pow(1.45f)
            val twinkle = if (u > 0.60f) {
                0.55f + 0.45f * sin(u * 38f + ray.twinklePhase)
            } else {
                1f
            }
            val masterAlpha = fade * twinkle
            if (masterAlpha <= 0.02f) continue

            val dNow = ray.maxDist * MxFireworkMath.dragDisplacement(u, ray.drag)
            val headX = cx + ray.cosA * dNow
            val headY = cy + ray.sinA * dNow + ray.gravity * u * u

            val uTail = (u - ray.trailSpan * (1f - u * 0.42f)).coerceAtLeast(0f)
            val uMid = (u + uTail) * 0.5f

            val dMid = ray.maxDist * MxFireworkMath.dragDisplacement(uMid, ray.drag)
            val midX = cx + ray.cosA * dMid
            val midY = cy + ray.sinA * dMid + ray.gravity * uMid * uMid

            val dTail = ray.maxDist * MxFireworkMath.dragDisplacement(uTail, ray.drag)
            val tailX = cx + ray.cosA * dTail
            val tailY = cy + ray.sinA * dTail + ray.gravity * uTail * uTail

            val wHead = ray.width * (0.45f + 0.55f * fade)

            // Back half of curved trail (fainter)
            strokePaint.color = ray.color
            strokePaint.strokeWidth = wHead * outerGlowScale * 0.65f
            strokePaint.alpha = (95f * masterAlpha).roundToInt().coerceIn(0, 255)
            canvas.drawLine(tailX, tailY, midX, midY, strokePaint)

            // Front half of curved trail (vibrant colored outer glow — high contrast on light/dark)
            strokePaint.strokeWidth = wHead * outerGlowScale
            strokePaint.alpha = (180f * masterAlpha).roundToInt().coerceIn(0, 255)
            canvas.drawLine(midX, midY, headX, headY, strokePaint)

            // Crisp bright inner core streak
            strokePaint.color = ray.hotColor
            strokePaint.strokeWidth = wHead * 0.85f
            strokePaint.alpha = (240f * masterAlpha).roundToInt().coerceIn(0, 255)
            canvas.drawLine(midX, midY, headX, headY, strokePaint)

            // Incandescent tip spark dot
            fillPaint.color = ray.color
            fillPaint.alpha = (170f * masterAlpha).roundToInt().coerceIn(0, 255)
            canvas.drawCircle(headX, headY, wHead * 1.35f, fillPaint)
            fillPaint.color = Color.WHITE
            fillPaint.alpha = (245f * masterAlpha).roundToInt().coerceIn(0, 255)
            canvas.drawCircle(headX, headY, wHead * 0.68f, fillPaint)
        }
    }

    companion object {
        fun create(
            bitmap: Bitmap,
            area: RectF,
            viewportWidth: Float,
            viewportHeight: Float,
            density: Float,
            random: Random,
            fromTopDropTarget: Boolean,
        ): FireworkAnimation {
            val palette = MxRemovalRenderers.extractVibrantPalette(bitmap)
            val driftUnit = (random.nextFloat() * 2f - 1f) * 0.72f
            val minDisplayIcon = min(48f * density, min(viewportWidth, viewportHeight) * 0.36f)
            val iconSize = max(max(area.width(), area.height()), minDisplayIcon)
            val plan = MxFireworkMath.planLaunch(
                iconCenterX = area.centerX(),
                iconCenterY = area.centerY(),
                iconSize = iconSize,
                viewportWidth = viewportWidth,
                viewportHeight = viewportHeight,
                density = density,
                driftUnit = driftUnit,
                fromTopDropTarget = fromTopDropTarget,
            )
            val displayArea = if (area.width() >= minDisplayIcon * 0.75f && !fromTopDropTarget) {
                area
            } else {
                val half = iconSize * 0.5f
                RectF(
                    plan.startX - half,
                    plan.startY - half,
                    plan.startX + half,
                    plan.startY + half,
                )
            }
            val scale = (plan.burstRadius / (155f * density)).coerceIn(0.42f, 1.15f)
            val burstR = plan.burstRadius

            val ignitionSparks = List(10) { i ->
                val angle = (i * 2f * PI / 10f).toFloat() + (random.nextFloat() - 0.5f) * 0.35f
                IgnitionSpark(
                    angle = angle,
                    distance = (16f + random.nextFloat() * 20f) * density * scale,
                    size = (1.6f + random.nextFloat() * 1.4f) * density * scale,
                    color = palette[i % palette.size],
                )
            }

            val ascentEmbers = List(22) { i ->
                AscentEmber(
                    spawnS = 0.04f + (i / 22f) * 0.90f + random.nextFloat() * 0.03f,
                    driftX = (random.nextFloat() - 0.5f) * 28f * density * scale,
                    fallY = (14f + random.nextFloat() * 24f) * density * scale,
                    size = (1.1f + random.nextFloat() * 1.5f) * density * scale,
                    life = 0.24f + random.nextFloat() * 0.22f,
                    phase = random.nextFloat() * 6.28f,
                    color = if (i % 3 == 0) 0xFFFFE599.toInt() else palette[i % palette.size],
                )
            }

            val primaryCount = 42
            val primaryRays = List(primaryCount) { i ->
                val angle = (i * 2f * PI / primaryCount).toFloat() + (random.nextFloat() - 0.5f) * 0.11f
                // Simulate a 3D spherical shell projected onto 2D: mix outer rim & foreshortened rays.
                val ringLayer = if (i % 3 == 0) 0.62f + random.nextFloat() * 0.24f
                else 0.80f + random.nextFloat() * 0.26f
                val color = palette[i % palette.size]
                BurstRay(
                    cosA = cos(angle),
                    sinA = sin(angle),
                    maxDist = burstR * ringLayer,
                    drag = 3.0f + random.nextFloat() * 1.0f,
                    gravity = burstR * (0.42f + random.nextFloat() * 0.26f),
                    trailSpan = 0.16f + random.nextFloat() * 0.09f,
                    width = (1.75f + random.nextFloat() * 1.05f) * density * scale,
                    life = 0.78f + random.nextFloat() * 0.22f,
                    twinklePhase = random.nextFloat() * 6.28f,
                    color = color,
                    hotColor = MxFireworkMath.hotCoreColor(color, 0.76f),
                )
            }

            val pistilCount = 18
            val pistilAccent = if (palette.size > 1) palette[1] else 0xFFFFE082.toInt()
            val pistilRays = List(pistilCount) { i ->
                val angle = (i * 2f * PI / pistilCount).toFloat() + 0.17f + (random.nextFloat() - 0.5f) * 0.16f
                val color = if (i % 2 == 0) 0xFFFFE082.toInt() else pistilAccent
                BurstRay(
                    cosA = cos(angle),
                    sinA = sin(angle),
                    maxDist = burstR * (0.28f + random.nextFloat() * 0.24f),
                    drag = 3.8f + random.nextFloat() * 0.9f,
                    gravity = burstR * (0.28f + random.nextFloat() * 0.18f),
                    trailSpan = 0.13f + random.nextFloat() * 0.06f,
                    width = (1.35f + random.nextFloat() * 0.75f) * density * scale,
                    life = 0.62f + random.nextFloat() * 0.20f,
                    twinklePhase = random.nextFloat() * 6.28f,
                    color = color,
                    hotColor = MxFireworkMath.hotCoreColor(color, 0.82f),
                )
            }

            val crackleStars = List(24) { i ->
                val angle = (i * 2f * PI / 24f).toFloat() + random.nextFloat() * 0.3f
                val dist = burstR * (0.42f + random.nextFloat() * 0.62f)
                val startBt = 0.22f + random.nextFloat() * 0.30f
                CrackleStar(
                    x = plan.apexX + cos(angle) * dist,
                    y = plan.apexY + sin(angle) * dist + burstR * 0.10f * startBt,
                    startBt = startBt,
                    life = 0.30f + random.nextFloat() * 0.24f,
                    fallY = burstR * (0.16f + random.nextFloat() * 0.18f),
                    radius = (3.4f + random.nextFloat() * 3.0f) * density * scale,
                    freq = 20f + random.nextFloat() * 14f,
                    phase = random.nextFloat() * 6.28f,
                    color = if (i % 3 == 0) Color.WHITE else palette[i % palette.size],
                )
            }

            val floatingEmbers = List(12) { i ->
                val angle = random.nextFloat() * 2f * PI.toFloat()
                val dist = burstR * (0.15f + random.nextFloat() * 0.65f)
                FloatingEmber(
                    x = plan.apexX + cos(angle) * dist,
                    y = plan.apexY + sin(angle) * dist,
                    driftX = (random.nextFloat() - 0.5f) * burstR * 0.18f,
                    fallY = burstR * (0.34f + random.nextFloat() * 0.28f),
                    size = (1.2f + random.nextFloat() * 1.2f) * density * scale,
                    phase = random.nextFloat() * 6.28f,
                    color = palette[i % palette.size],
                )
            }

            return FireworkAnimation(
                bitmap = bitmap,
                iconArea = displayArea,
                plan = plan,
                palette = palette,
                ignitionSparks = ignitionSparks,
                ascentEmbers = ascentEmbers,
                primaryRays = primaryRays,
                pistilRays = pistilRays,
                crackleStars = crackleStars,
                floatingEmbers = floatingEmbers,
                density = density,
                viewportWidth = viewportWidth,
                viewportHeight = viewportHeight,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 3. VORTEX (漩涡吸入 — icon fragments spiral into a glowing black-hole core)
// ---------------------------------------------------------------------------
private class VortexAnimation(
    private val bitmap: Bitmap,
    private val area: RectF,
    private val fragments: List<VortexFragment>,
    private val accentColor: Int,
    private val density: Float,
) : MxRemovalAnimation {

    data class VortexFragment(
        val source: Rect,
        val radius: Float,
        val angle: Float,
        val angularVelocity: Float,
        val delay: Float,
    )

    override val durationMs: Long = 740L

    private val cx = area.centerX()
    private val cy = area.centerY()
    private val maxRadius = hypot(area.width() * 0.5f, area.height() * 0.5f).coerceAtLeast(1f)
    private val halfW = area.width() * TILE_SIZE / MxRemovalRenderers.SAMPLE_SIZE / 2f
    private val halfH = area.height() * TILE_SIZE / MxRemovalRenderers.SAMPLE_SIZE / 2f
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val destination = RectF()
    private val arcRect = RectF()
    private val hotAccent = MxFireworkMath.hotCoreColor(accentColor, 0.7f)

    override fun computeBounds(out: Rect) {
        val pad = maxRadius * 0.6f + 24f * density
        RectF(area).apply { inset(-pad, -pad) }.roundOut(out)
    }

    override fun draw(canvas: Canvas, progress: Float) {
        val p = progress.coerceIn(0f, 1f)

        // Subtle glowing accretion swirl arcs behind the spiralling tiles.
        if (p in 0.02f..0.95f) {
            val swirlIn = (p / 0.14f).coerceIn(0f, 1f)
            val swirlOut = (1f - ((p - 0.70f) / 0.25f).coerceIn(0f, 1f))
            val env = swirlIn * swirlOut
            val ringRadius = maxRadius * (0.22f + 1.12f * (1f - p * 0.84f))
            val baseAngle = p * 560f
            arcRect.set(cx - ringRadius, cy - ringRadius, cx + ringRadius, cy + ringRadius)

            // Dark-core singularity backdrop for clear contrast on light & dark wallpapers.
            corePaint.color = 0xFF141826.toInt()
            corePaint.alpha = (115f * env).roundToInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, max(4f * density, ringRadius * 0.34f), corePaint)

            ringPaint.color = accentColor
            ringPaint.strokeWidth = (3.4f * density) * (0.5f + 0.5f * env)
            ringPaint.alpha = (185f * env).roundToInt().coerceIn(0, 255)
            canvas.drawArc(arcRect, baseAngle, 135f, false, ringPaint)
            canvas.drawArc(arcRect, baseAngle + 180f, 135f, false, ringPaint)

            // Inner fast ring
            val innerR = ringRadius * 0.54f
            arcRect.set(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
            ringPaint.color = hotAccent
            ringPaint.strokeWidth = 2.0f * density * (0.4f + 0.6f * env)
            ringPaint.alpha = (220f * env).roundToInt().coerceIn(0, 255)
            canvas.drawArc(arcRect, baseAngle * 1.45f + 45f, 150f, false, ringPaint)
            canvas.drawArc(arcRect, baseAngle * 1.45f + 225f, 150f, false, ringPaint)
        }

        // Icon fragments spiral rapidly inward with tangential stretch.
        for (fragment in fragments) {
            val t = ((p - fragment.delay) / (1f - fragment.delay)).coerceIn(0f, 1f)
            if (t >= 0.99f) continue

            val recoil = 1f + 0.10f * sin((t / 0.18f).coerceAtMost(1f) * PI).toFloat()
            val radialCollapse = (1f - t.pow(1.75f)).coerceIn(0f, 1f)
            val r = fragment.radius * recoil * radialCollapse
            val theta = fragment.angle + fragment.angularVelocity * t.pow(2.05f)
            val x = cx + cos(theta) * r
            val y = cy + sin(theta) * r

            val stretch = 1f + 0.85f * sin(t * PI).toFloat()
            val shrink = (1f - t * 0.82f).coerceAtLeast(0.12f)
            val alpha = (255f * (1f - t.pow(2.4f))).roundToInt().coerceIn(0, 255)
            if (alpha <= 2) continue

            bitmapPaint.alpha = alpha
            destination.set(
                x - halfW * shrink * stretch,
                y - halfH * shrink * (1f - 0.25f * sin(t * PI).toFloat()),
                x + halfW * shrink * stretch,
                y + halfH * shrink * (1f - 0.25f * sin(t * PI).toFloat()),
            )
            val checkpoint = canvas.save()
            // Align elongation tangent to the spiral path.
            canvas.rotate(Math.toDegrees(theta.toDouble()).toFloat() + 90f, x, y)
            canvas.drawBitmap(bitmap, fragment.source, destination, bitmapPaint)
            canvas.restoreToCount(checkpoint)
        }

        // Pinprick closing flash right as the last particles vanish into the core.
        if (p > 0.74f) {
            val ft = ((p - 0.74f) / 0.26f).coerceIn(0f, 1f)
            val pulse = sin(ft * PI).toFloat()
            val starR = (10f * density) * (0.4f + 0.9f * pulse)
            ringPaint.color = hotAccent
            ringPaint.alpha = (220f * pulse).roundToInt().coerceIn(0, 255)
            MxRemovalRenderers.drawFourPointStar(canvas, cx, cy, starR, ringPaint)

            corePaint.color = Color.WHITE
            corePaint.alpha = (240f * pulse).roundToInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, 3.2f * density * pulse, corePaint)
        }
    }

    companion object {
        private const val TILE_SIZE = 8

        fun create(
            bitmap: Bitmap,
            area: RectF,
            density: Float,
            random: Random,
        ): VortexAnimation? {
            val sample = MxRemovalRenderers.SAMPLE_SIZE
            val maxR = hypot(area.width() * 0.5f, area.height() * 0.5f).coerceAtLeast(1f)
            val fragments = buildList {
                for (y in 0 until sample step TILE_SIZE) {
                    for (x in 0 until sample step TILE_SIZE) {
                        if (bitmap.getPixel(x + TILE_SIZE / 2, y + TILE_SIZE / 2) ushr 24 < 24) {
                            continue
                        }
                        val px = ((x + TILE_SIZE / 2f) / sample - 0.5f) * area.width()
                        val py = ((y + TILE_SIZE / 2f) / sample - 0.5f) * area.height()
                        val r = hypot(px, py)
                        val angle = atan2(py, px)
                        // Inner fragments get pulled into the singularity slightly ahead of outer ones.
                        val delay = (r / maxR) * 0.22f + random.nextFloat() * 0.05f
                        add(
                            VortexFragment(
                                source = Rect(x, y, x + TILE_SIZE, y + TILE_SIZE),
                                radius = r,
                                angle = angle,
                                angularVelocity = (1.85f + random.nextFloat() * 0.75f) * (2f * PI.toFloat()),
                                delay = delay.coerceIn(0f, 0.30f),
                            )
                        )
                    }
                }
            }
            if (fragments.isEmpty()) return null
            val palette = MxRemovalRenderers.extractVibrantPalette(bitmap)
            return VortexAnimation(bitmap, area, fragments, palette[0], density)
        }
    }
}

// ---------------------------------------------------------------------------
// 4. SHATTER (碎裂坠落 — irregular polygonal glass shards tumble & fall)
// ---------------------------------------------------------------------------
private class ShatterAnimation(
    private val area: RectF,
    private val shards: List<Shard>,
    private val crackPath: Path,
    shader: BitmapShader,
    private val gravity: Float,
    private val density: Float,
) : MxRemovalAnimation {

    data class Shard(
        val path: Path,
        val cx: Float,
        val cy: Float,
        val vx: Float,
        val vy: Float,
        val spin: Float,
        val tumbleSpeed: Float,
        val tumblePhase: Float,
        val delay: Float,
    )

    override val durationMs: Long = 820L

    private val shardPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        this.shader = shader
    }
    private val glintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val crackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = max(1.1f, 1.35f * density)
        strokeJoin = Paint.Join.BEVEL
    }

    override fun computeBounds(out: Rect) {
        val padX = shards.maxOf { abs(it.vx) } + area.width()
        val padTop = shards.maxOf { abs(min(0f, it.vy)) } + area.height()
        val padBottom = gravity + shards.maxOf { max(0f, it.vy) } + area.height()
        RectF(
            area.left - padX,
            area.top - padTop,
            area.right + padX,
            area.bottom + padBottom,
        ).roundOut(out)
    }

    override fun draw(canvas: Canvas, progress: Float) {
        val p = progress.coerceIn(0f, 1f)

        // Initial fracture flash before pieces separate (0.00 .. 0.14)
        if (p < 0.14f) {
            val flashT = p / 0.14f
            val alpha = (240f * sin(flashT * PI).toFloat()).roundToInt().coerceIn(0, 255)
            if (alpha > 2) {
                val cp = canvas.save()
                canvas.translate(area.left, area.top)
                crackPaint.color = 0xFF1A1A24.toInt()
                crackPaint.strokeWidth = max(2.2f, 2.4f * density)
                crackPaint.alpha = (alpha * 0.55f).roundToInt()
                canvas.drawPath(crackPath, crackPaint)
                crackPaint.color = Color.WHITE
                crackPaint.strokeWidth = max(1.2f, 1.45f * density)
                crackPaint.alpha = alpha
                canvas.drawPath(crackPath, crackPaint)
                canvas.restoreToCount(cp)
            }
        }

        val motionStart = 0.05f
        val moveP = ((p - motionStart) / (1f - motionStart)).coerceIn(0f, 1f)

        for (shard in shards) {
            val t = ((moveP - shard.delay) / (1f - shard.delay)).coerceIn(0f, 1f)
            val fade = if (t < 0.64f) 1f else (1f - (t - 0.64f) / 0.36f).pow(1.4f)
            val alpha = (255f * fade).roundToInt().coerceIn(0, 255)
            if (alpha <= 2) continue

            val tx = area.left + shard.cx + shard.vx * t
            val ty = area.top + shard.cy + shard.vy * t + 0.5f * gravity * t * t
            val tumble = cos(shard.tumbleSpeed * t + shard.tumblePhase)
            // Keep a minimum sliver width so shards stay visible during edge-on flip.
            val flipX = if (abs(tumble) < 0.12f) (if (tumble >= 0f) 0.12f else -0.12f) else tumble

            val checkpoint = canvas.save()
            canvas.translate(tx, ty)
            canvas.rotate(shard.spin * t)
            canvas.scale(flipX, 1f)
            canvas.translate(-shard.cx, -shard.cy)

            shardPaint.alpha = alpha
            canvas.drawPath(shard.path, shardPaint)

            // Crisp specular glass glint when a tumbling shard catches the light.
            if (t > 0.05f && abs(tumble) in 0.16f..0.48f) {
                val glintStrength = 1f - abs(abs(tumble) - 0.32f) / 0.16f
                glintPaint.alpha = (110f * glintStrength * fade).roundToInt().coerceIn(0, 255)
                canvas.drawPath(shard.path, glintPaint)
            }
            canvas.restoreToCount(checkpoint)
        }
    }

    companion object {
        private const val GRID = 4

        fun create(
            bitmap: Bitmap,
            area: RectF,
            viewportHeight: Float,
            density: Float,
            random: Random,
        ): ShatterAnimation? {
            val w = area.width()
            val h = area.height()
            val sample = MxRemovalRenderers.SAMPLE_SIZE
            val shaderMatrix = Matrix().apply {
                setScale(w / sample.toFloat(), h / sample.toFloat())
            }
            val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(shaderMatrix)
            }

            // Build jittered (GRID+1) x (GRID+1) vertices in local [0..w, 0..h] coordinates.
            val vxGrid = Array(GRID + 1) { FloatArray(GRID + 1) }
            val vyGrid = Array(GRID + 1) { FloatArray(GRID + 1) }
            val cellW = w / GRID
            val cellH = h / GRID
            for (r in 0..GRID) {
                for (c in 0..GRID) {
                    val jitterX = if (c == 0 || c == GRID) 0f else (random.nextFloat() - 0.5f) * cellW * 0.58f
                    val jitterY = if (r == 0 || r == GRID) 0f else (random.nextFloat() - 0.5f) * cellH * 0.58f
                    vxGrid[r][c] = c * cellW + jitterX
                    vyGrid[r][c] = r * cellH + jitterY
                }
            }

            val fallScale = min(1f, max(0.32f, viewportHeight / (720f * density)))
            val gravity = 680f * density * fallScale
            val burstSpread = max(w, h) * 0.92f
            val crackPath = Path()
            val shards = ArrayList<Shard>(GRID * GRID * 2)

            fun hasOpaquePixel(px: Float, py: Float): Boolean {
                val sx = (px / w * sample).roundToInt().coerceIn(0, sample - 1)
                val sy = (py / h * sample).roundToInt().coerceIn(0, sample - 1)
                return bitmap.getPixel(sx, sy) ushr 24 >= 20
            }

            fun addTriangle(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
                val cx = (x0 + x1 + x2) / 3f
                val cy = (y0 + y1 + y2) / 3f
                val opaque = hasOpaquePixel(cx, cy) ||
                    hasOpaquePixel((cx + x0) * 0.5f, (cy + y0) * 0.5f) ||
                    hasOpaquePixel((cx + x1) * 0.5f, (cy + y1) * 0.5f) ||
                    hasOpaquePixel((cx + x2) * 0.5f, (cy + y2) * 0.5f)
                if (!opaque) return

                val path = Path().apply {
                    moveTo(x0, y0)
                    lineTo(x1, y1)
                    lineTo(x2, y2)
                    close()
                }
                crackPath.moveTo(x0, y0)
                crackPath.lineTo(x1, y1)
                crackPath.lineTo(x2, y2)
                crackPath.close()

                val nx = (cx - w * 0.5f) / max(1f, w * 0.5f)
                val ny = (cy - h * 0.5f) / max(1f, h * 0.5f)
                // Upper shards start falling slightly later; lower shards detach immediately.
                val delay = ((1f - (cy / max(1f, h))) * 0.08f + random.nextFloat() * 0.04f)
                shards.add(
                    Shard(
                        path = path,
                        cx = cx,
                        cy = cy,
                        vx = nx * burstSpread * (0.55f + random.nextFloat() * 0.7f) +
                            (random.nextFloat() - 0.5f) * 18f * density * fallScale,
                        vy = (ny * 0.35f - 0.55f - random.nextFloat() * 0.45f) *
                            burstSpread * (0.75f + 0.35f * fallScale),
                        spin = (random.nextFloat() - 0.5f) * 340f + nx * 120f,
                        tumbleSpeed = (2.4f + random.nextFloat() * 3.8f) * (if (random.nextBoolean()) 1f else -1f),
                        tumblePhase = random.nextFloat() * 1.2f,
                        delay = delay.coerceIn(0f, 0.14f),
                    )
                )
            }

            for (r in 0 until GRID) {
                for (c in 0 until GRID) {
                    val x00 = vxGrid[r][c]
                    val y00 = vyGrid[r][c]
                    val x10 = vxGrid[r][c + 1]
                    val y10 = vyGrid[r][c + 1]
                    val x01 = vxGrid[r + 1][c]
                    val y01 = vyGrid[r + 1][c]
                    val x11 = vxGrid[r + 1][c + 1]
                    val y11 = vyGrid[r + 1][c + 1]
                    if ((r + c) % 2 == 0) {
                        addTriangle(x00, y00, x10, y10, x11, y11)
                        addTriangle(x00, y00, x11, y11, x01, y01)
                    } else {
                        addTriangle(x00, y00, x10, y10, x01, y01)
                        addTriangle(x10, y10, x11, y11, x01, y01)
                    }
                }
            }

            return if (shards.isEmpty()) null else ShatterAnimation(area, shards, crackPath, shader, gravity, density)
        }
    }
}

// ---------------------------------------------------------------------------
// 5. STARDUST (星尘飘散 — progressive breeze erosion with twinkling star dust)
// ---------------------------------------------------------------------------
private class StardustAnimation(
    private val bitmap: Bitmap,
    private val area: RectF,
    private val grains: List<Grain>,
    private val glints: List<StarGlint>,
    private val density: Float,
) : MxRemovalAnimation {

    data class Grain(
        val source: Rect,
        val normX: Float,
        val normY: Float,
        val start: Float,
        val duration: Float,
        val driftX: Float,
        val driftY: Float,
        val waveAmp: Float,
        val waveFreq: Float,
        val phase: Float,
        val radius: Float,
        val glowColor: Int,
    )

    data class StarGlint(
        val originX: Float,
        val originY: Float,
        val start: Float,
        val duration: Float,
        val driftX: Float,
        val driftY: Float,
        val waveAmp: Float,
        val radius: Float,
        val phase: Float,
        val color: Int,
    )

    override val durationMs: Long = 960L

    private val halfW = area.width() * TILE_SIZE / MxRemovalRenderers.SAMPLE_SIZE / 2f
    private val halfH = area.height() * TILE_SIZE / MxRemovalRenderers.SAMPLE_SIZE / 2f
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dustPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val destination = RectF()

    override fun computeBounds(out: Rect) {
        val maxDriftX = grains.maxOf { abs(it.driftX) + it.waveAmp } + 24f * density
        val maxDriftY = grains.maxOf { abs(it.driftY) + it.waveAmp } + 24f * density
        RectF(
            area.left - maxDriftX,
            area.top - maxDriftY,
            area.right + maxDriftX,
            area.bottom + maxDriftY,
        ).roundOut(out)
    }

    override fun draw(canvas: Canvas, progress: Float) {
        val p = progress.coerceIn(0f, 1f)

        for (grain in grains) {
            val baseX = area.left + grain.normX * area.width()
            val baseY = area.top + grain.normY * area.height()

            if (p <= grain.start) {
                // Intact pixel tile waiting for the stardust breeze to sweep over it.
                bitmapPaint.alpha = 255
                destination.set(baseX - halfW, baseY - halfH, baseX + halfW, baseY + halfH)
                canvas.drawBitmap(bitmap, grain.source, destination, bitmapPaint)
                continue
            }

            val t = ((p - grain.start) / grain.duration).coerceIn(0f, 1f)
            if (t >= 1f) continue

            val ease = t.pow(1.22f)
            val sway = sin(t * grain.waveFreq + grain.phase) * grain.waveAmp * t
            val x = baseX + grain.driftX * ease + sway
            val y = baseY + grain.driftY * ease - cos(t * grain.waveFreq * 0.7f + grain.phase) * grain.waveAmp * 0.45f * t

            // Cross-fade from crisp icon tile into glowing round stardust mote during first 28%.
            val morph = (t / 0.28f).coerceIn(0f, 1f)
            val fade = (1f - t).pow(1.35f)
            val twinkle = 0.62f + 0.38f * sin(t * 20f + grain.phase)

            if (morph < 1f) {
                val tileScale = 1f - 0.35f * morph
                bitmapPaint.alpha = (255f * (1f - morph)).roundToInt().coerceIn(0, 255)
                destination.set(
                    x - halfW * tileScale,
                    y - halfH * tileScale,
                    x + halfW * tileScale,
                    y + halfH * tileScale,
                )
                canvas.drawBitmap(bitmap, grain.source, destination, bitmapPaint)
            }

            val dustAlpha = (235f * morph * fade * twinkle).roundToInt().coerceIn(0, 255)
            if (dustAlpha > 2) {
                val r = grain.radius * (0.45f + 0.65f * fade)
                dustPaint.color = grain.glowColor
                dustPaint.alpha = dustAlpha
                canvas.drawCircle(x, y, r, dustPaint)
                if (twinkle > 0.85f) {
                    dustPaint.color = Color.WHITE
                    dustPaint.alpha = (dustAlpha * 0.75f).roundToInt()
                    canvas.drawCircle(x, y, r * 0.45f, dustPaint)
                }
            }
        }

        // Dedicated 4-point shimmering star sparkles drifting along the breeze.
        for (glint in glints) {
            val t = (p - glint.start) / glint.duration
            if (t <= 0f || t >= 1f) continue
            val ease = t.pow(1.15f)
            val x = glint.originX + glint.driftX * ease + sin(t * 7.5f + glint.phase) * glint.waveAmp * t
            val y = glint.originY + glint.driftY * ease
            val envelope = sin(t * PI).toFloat()
            val twinkle = 0.45f + 0.55f * abs(sin(t * 16f + glint.phase))
            val alpha = (240f * envelope * twinkle).roundToInt().coerceIn(0, 255)
            if (alpha <= 3) continue

            starPaint.color = glint.color
            starPaint.alpha = alpha
            MxRemovalRenderers.drawFourPointStar(canvas, x, y, glint.radius * (0.65f + 0.45f * twinkle), starPaint)
        }
    }

    companion object {
        private const val TILE_SIZE = 4

        fun create(
            bitmap: Bitmap,
            area: RectF,
            viewportWidth: Float,
            viewportHeight: Float,
            density: Float,
            random: Random,
        ): StardustAnimation? {
            val sample = MxRemovalRenderers.SAMPLE_SIZE
            val span = max(area.width(), area.height())
            val breezeScale = max(span * 1.55f, 84f * density)
            // Keep stardust drifting inside the viewport when triggered near the top or right edge.
            val nearTop = area.centerY() < viewportHeight * 0.24f
            val nearRight = area.centerX() > viewportWidth * 0.78f
            val dirX = if (nearRight) -1f else 1f
            val dirY = if (nearTop) 1f else -1f
            val grains = ArrayList<Grain>(200)
            val starCandidates = ArrayList<Pair<Float, Float>>(64)
            val palette = MxRemovalRenderers.extractVibrantPalette(bitmap)

            for (y in 0 until sample step TILE_SIZE) {
                for (x in 0 until sample step TILE_SIZE) {
                    val pixel = bitmap.getPixel(x + TILE_SIZE / 2, y + TILE_SIZE / 2)
                    if (pixel ushr 24 < 24) continue
                    val nx = (x + TILE_SIZE / 2f) / sample
                    val ny = (y + TILE_SIZE / 2f) / sample
                    // Erosion sweeps from the downwind corner across the icon.
                    val leadX = if (dirX > 0f) 1f - nx else nx
                    val leadY = if (dirY > 0f) 1f - ny else ny
                    val wave = (leadX * 0.62f + leadY * 0.38f).coerceIn(0f, 1f)
                    val start = (wave * 0.42f + random.nextFloat() * 0.12f).coerceIn(0f, 0.54f)
                    val duration = (0.42f + random.nextFloat() * 0.22f).coerceAtMost(1f - start)
                    val glow = MxFireworkMath.enhanceFireworkColor(pixel)

                    grains.add(
                        Grain(
                            source = Rect(x, y, x + TILE_SIZE, y + TILE_SIZE),
                            normX = nx,
                            normY = ny,
                            start = start,
                            duration = duration.coerceAtLeast(0.24f),
                            driftX = dirX * breezeScale * (0.45f + random.nextFloat() * 0.75f),
                            driftY = dirY * breezeScale * (0.30f + random.nextFloat() * 0.58f),
                            waveAmp = (5f + random.nextFloat() * 10f) * density * (span / (56f * density)).coerceIn(0.6f, 1.25f),
                            waveFreq = 5.5f + random.nextFloat() * 4.5f,
                            phase = random.nextFloat() * 6.28f,
                            radius = max(1.5f * density, span * (0.030f + random.nextFloat() * 0.024f)),
                            glowColor = glow,
                        )
                    )
                    if (random.nextFloat() < 0.22f) {
                        starCandidates.add(nx to ny)
                    }
                }
            }
            if (grains.isEmpty()) return null

            val glintCount = min(30, max(16, starCandidates.size))
            val glints = List(glintCount) { i ->
                val (nx, ny) = if (starCandidates.isNotEmpty()) {
                    starCandidates[i % starCandidates.size]
                } else {
                    random.nextFloat() to random.nextFloat()
                }
                val leadX = if (dirX > 0f) 1f - nx else nx
                val leadY = if (dirY > 0f) 1f - ny else ny
                val wave = (leadX * 0.62f + leadY * 0.38f).coerceIn(0f, 1f)
                val start = (wave * 0.44f + 0.04f + random.nextFloat() * 0.10f).coerceIn(0f, 0.62f)
                StarGlint(
                    originX = area.left + nx * area.width(),
                    originY = area.top + ny * area.height(),
                    start = start,
                    duration = (0.36f + random.nextFloat() * 0.22f).coerceAtMost(1f - start).coerceAtLeast(0.22f),
                    driftX = dirX * breezeScale * (0.55f + random.nextFloat() * 0.65f),
                    driftY = dirY * breezeScale * (0.36f + random.nextFloat() * 0.52f),
                    waveAmp = (6f + random.nextFloat() * 9f) * density,
                    radius = (3.2f + random.nextFloat() * 2.8f) * density * (span / (56f * density)).coerceIn(0.65f, 1.25f),
                    phase = random.nextFloat() * 6.28f,
                    color = if (i % 3 == 0) Color.WHITE else palette[i % palette.size],
                )
            }
            return StardustAnimation(bitmap, area, grains, glints, density)
        }
    }
}
