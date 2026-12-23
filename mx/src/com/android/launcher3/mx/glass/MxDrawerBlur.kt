package com.android.launcher3.mx.glass

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.ViewRootImpl
import androidx.annotation.StringRes
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherPrefChangeListener
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.allapps.ActivityAllAppsContainerView
import com.android.launcher3.mx.glass.MxGlassShaders.setGlassRect
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap

/** App drawer background blur style. Keys are persisted; do not rename them. */
enum class MxDrawerBlurStyle(
    val key: String,
    @StringRes val labelRes: Int,
    @StringRes val summaryRes: Int,
) {
    /** Upstream solid or system-blur drawer background; MX hooks are skipped. */
    OFF(
        "off",
        R.string.mx_drawer_blur_off,
        R.string.mx_drawer_blur_off_summary,
    ),
    /** Live Gaussian blur of the workspace & wallpaper behind a lighter translucent sheet. */
    LIGHT(
        "light",
        R.string.mx_drawer_blur_light,
        R.string.mx_drawer_blur_light_summary,
    ),
    /** Snapshot-based frosted glass matching MX folder glass (wallpaper + blurred workspace + edge). */
    FROSTED(
        "frosted",
        R.string.mx_drawer_blur_frosted,
        R.string.mx_drawer_blur_frosted_summary,
    ),
    /** Frosted glass plus AGSL edge refraction and a specular rim (refraction needs API 33+). */
    LIQUID(
        "liquid",
        R.string.mx_drawer_blur_liquid,
        R.string.mx_drawer_blur_liquid_summary,
    );

    companion object {
        @JvmStatic
        fun fromKey(key: String?): MxDrawerBlurStyle =
            entries.firstOrNull { it.key == key } ?: OFF
    }
}

/**
 * Manages optional Gaussian blur and glass rendering for the App Drawer.
 *
 * - [MxDrawerBlurStyle.OFF]: upstream behavior.
 * - [MxDrawerBlurStyle.LIGHT]: live `RenderEffect` blur on the Workspace layer synchronized with
 *   drawer transition progress + cross-window wallpaper blur + lighter translucent panel.
 * - [MxDrawerBlurStyle.FROSTED] / [MxDrawerBlurStyle.LIQUID]: reuses [MxGlassMaterial] and
 *   [MxGlassShaders] with a cached Workspace snapshot [RenderNode] so scrolling stays fast.
 */
object MxDrawerBlur {

    @JvmField
    val STYLE = LauncherPrefs.backedUpItem("mx_drawer_blur", MxDrawerBlurStyle.OFF.key)

    @Volatile private var cachedStyle = MxDrawerBlurStyle.OFF
    @Volatile private var initialized = false
    private var prefs: LauncherPrefs? = null

    /** Views to invalidate whenever the user changes the drawer blur preference. */
    private val trackedViews: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())
    private val sessions = WeakHashMap<View, DrawerBlurSession>()

    private val prefListener = LauncherPrefChangeListener { key ->
        if (key == STYLE.sharedPrefKey) {
            reload()
            MAIN_EXECUTOR.execute {
                sessions.values.forEach(DrawerBlurSession::clear)
                trackedViews.toList().forEach(View::invalidate)
            }
        }
    }

    @JvmStatic
    fun style(context: Context): MxDrawerBlurStyle {
        ensureInitialized(context)
        return cachedStyle
    }

    @JvmStatic
    fun isEnabled(context: Context): Boolean = style(context) != MxDrawerBlurStyle.OFF

    /** Translucent panel tint color for the drawer sheet when MX blur is active. */
    @JvmStatic
    fun panelColor(context: Context): Int {
        val current = style(context)
        val isDark = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val rgb = if (isDark) 0x1A1B20 else 0xF7F8FA
        val alpha = when (current) {
            MxDrawerBlurStyle.LIGHT -> if (isDark) 0x99 else 0xA6
            MxDrawerBlurStyle.FROSTED -> if (isDark) 0x7A else 0x80
            MxDrawerBlurStyle.LIQUID -> if (isDark) 0x52 else 0x58
            MxDrawerBlurStyle.OFF -> 0xFF
        }
        return (alpha shl 24) or rgb
    }

    /**
     * Updates live blur (for [MxDrawerBlurStyle.LIGHT]) or snapshot lifecycle
     * (for [MxDrawerBlurStyle.FROSTED] / [MxDrawerBlurStyle.LIQUID]).
     *
     * @param progress `0f` when drawer is fully open, `1f` when fully closed.
     */
    @JvmStatic
    fun onTransitionProgress(
        launcher: Launcher?,
        appsView: View?,
        progress: Float,
    ) {
        if (launcher == null || appsView == null) return
        val current = style(launcher)
        val openAmount = (1f - progress).coerceIn(0f, 1f)
        val session = sessions.getOrPut(appsView) { DrawerBlurSession(launcher) }

        if (current == MxDrawerBlurStyle.OFF || openAmount <= 0.001f) {
            session.clearWorkspaceBlur(launcher)
            if (openAmount <= 0.001f) {
                session.clearSnapshot()
                session.setCrossWindowVisible(false)
            }
            return
        }

        if (current == MxDrawerBlurStyle.LIGHT) {
            session.clearSnapshot()
            session.applyLiveWorkspaceBlur(launcher, openAmount)
        } else {
            session.clearWorkspaceBlur(launcher)
            if (!session.hasSnapshot) {
                session.captureWorkspaceSnapshot(launcher)
            }
        }
    }

    /**
     * Draws the blurred backdrop layer beneath the translucent drawer panel body.
     * Called from [ActivityAllAppsContainerView.drawOnScrimWithScaleAndBottomOffset].
     */
    @JvmStatic
    fun drawBackdrop(
        appsView: View,
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cornerRadius: Float,
    ) {
        val context = appsView.context
        val current = style(context)
        if (current == MxDrawerBlurStyle.OFF || !canvas.isHardwareAccelerated) return

        trackedViews.add(appsView)
        val session = sessions.getOrPut(appsView) { DrawerBlurSession(context) }

        // Layer 1: cross-window wallpaper blur (API 31+, when allowed by WindowManager).
        session.drawWallpaperBlur(context, canvas, appsView, left, top, right, bottom, cornerRadius)

        // Layer 2: snapshot-based workspace blur + optional liquid glass refraction.
        if (current == MxDrawerBlurStyle.FROSTED || current == MxDrawerBlurStyle.LIQUID) {
            session.drawWorkspaceSnapshot(canvas, current, left, top, right, bottom, cornerRadius)
        }
    }

    /** Draws the optional edge highlight / liquid specular rim over the drawer sheet. */
    @JvmStatic
    fun drawEdge(
        appsView: View,
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cornerRadius: Float,
    ) {
        val context = appsView.context
        val current = style(context)
        if (current != MxDrawerBlurStyle.FROSTED && current != MxDrawerBlurStyle.LIQUID) return
        if (!canvas.isHardwareAccelerated) return
        val session = sessions.getOrPut(appsView) { DrawerBlurSession(context) }
        val glassStyle = if (current == MxDrawerBlurStyle.LIQUID) {
            MxGlassStyle.LIQUID
        } else {
            MxGlassStyle.FROSTED
        }
        session.material.drawEdge(canvas, glassStyle, left, top, right, bottom, cornerRadius)
    }

    private fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val p = LauncherPrefs.get(context)
            prefs = p
            reload()
            p.addListener(prefListener, STYLE)
            initialized = true
        }
    }

    private fun reload() {
        val p = prefs ?: return
        cachedStyle = MxDrawerBlurStyle.fromKey(p.get(STYLE))
    }

    private class DrawerBlurSession(context: Context) {
        val material = MxGlassMaterial(context, MxGlassMaterial.Surface.PANEL)
        private val lightBlurMaxPx = material.dp(24f)
        private val glassBlurPx = material.dp(34f)
        private val snapshotNode = RenderNode("MxDrawerWorkspaceBackdrop")
        private val outline = Outline()
        private var refractionShader: RuntimeShader? = null
        private var crossWindowDrawable: Drawable? = null
        private var lastLiveBlurRadius = 0f
        var hasSnapshot = false
            private set

        fun applyLiveWorkspaceBlur(launcher: Launcher, openAmount: Float) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
            val radius = (lightBlurMaxPx * openAmount).coerceAtLeast(0f)
            if (kotlin.math.abs(radius - lastLiveBlurRadius) < 0.5f && radius > 0f) return
            lastLiveBlurRadius = radius
            val workspace = launcher.workspace ?: return
            if (radius < 1f) {
                workspace.setRenderEffect(null)
            } else {
                workspace.setRenderEffect(
                    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP),
                )
            }
        }

        fun clearWorkspaceBlur(launcher: Launcher) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
            if (lastLiveBlurRadius <= 0f) return
            lastLiveBlurRadius = 0f
            launcher.workspace?.setRenderEffect(null)
        }

        fun captureWorkspaceSnapshot(launcher: Launcher) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
            val workspace = launcher.workspace ?: return
            val hotseat = launcher.hotseat
            val w = launcher.dragLayer?.width ?: workspace.width
            val h = launcher.dragLayer?.height ?: workspace.height
            if (w <= 0 || h <= 0) return

            try {
                snapshotNode.setPosition(0, 0, w, h)
                val recording = snapshotNode.beginRecording(w, h)
                try {
                    workspace.draw(recording)
                    if (hotseat != null && hotseat.visibility == View.VISIBLE) {
                        val save = recording.save()
                        recording.translate(hotseat.left.toFloat(), hotseat.top.toFloat())
                        hotseat.draw(recording)
                        recording.restoreToCount(save)
                    }
                } finally {
                    snapshotNode.endRecording()
                }
                hasSnapshot = true
            } catch (_: RuntimeException) {
                hasSnapshot = false
            }
        }

        fun drawWorkspaceSnapshot(
            canvas: Canvas,
            style: MxDrawerBlurStyle,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            cornerRadius: Float,
        ) {
            if (!hasSnapshot || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
            if (!snapshotNode.hasDisplayList()) return

            outline.setRoundRect(
                left.toInt(), top.toInt(), right.toInt(), bottom.toInt(), cornerRadius,
            )
            snapshotNode.setOutline(outline)
            snapshotNode.clipToOutline = true

            val blur = RenderEffect.createBlurEffect(glassBlurPx, glassBlurPx, Shader.TileMode.CLAMP)
            snapshotNode.setRenderEffect(
                if (style == MxDrawerBlurStyle.LIQUID && Build.VERSION.SDK_INT >= 33) {
                    val shader = refractionShader
                        ?: MxGlassShaders.refraction().also { refractionShader = it }
                    shader.setGlassRect(left, top, right, bottom, cornerRadius)
                    shader.setFloatUniform("bezel", material.dp(24f))
                    shader.setFloatUniform("strength", material.dp(10f))
                    shader.setFloatUniform("dispersion", material.dp(1.5f))
                    MxGlassShaders.refractedBlur(blur, shader)
                } else {
                    blur
                },
            )
            canvas.drawRenderNode(snapshotNode)
        }

        fun drawWallpaperBlur(
            context: Context,
            canvas: Canvas,
            view: View,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            cornerRadius: Float,
        ) {
            if (!MxGlass.canBlurBehindWindow(context, canvas)) return
            val drawable = crossWindowDrawable ?: createBackgroundBlurDrawable(view)?.also {
                crossWindowDrawable = it
            } ?: return
            BlurReflect.apply(
                drawable = drawable,
                radiusPx = glassBlurPx.toInt(),
                cornerRadius = cornerRadius,
                visible = true,
            )
            drawable.setBounds(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
            drawable.draw(canvas)
        }

        fun setCrossWindowVisible(visible: Boolean) {
            val drawable = crossWindowDrawable ?: return
            BlurReflect.setVisible(drawable, visible)
        }

        private fun createBackgroundBlurDrawable(view: View): Drawable? =
            BlurReflect.create(view)

        fun clearSnapshot() {
            hasSnapshot = false
            snapshotNode.discardDisplayList()
        }

        fun clear() {
            clearSnapshot()
            setCrossWindowVisible(false)
            lastLiveBlurRadius = 0f
        }
    }

    /** Caches reflective handles to `BackgroundBlurDrawable` so all flavors compile without stubs. */
    private object BlurReflect {
        private var resolvedCreate = false
        private var createMethod: Method? = null
        private var resolvedDrawable: Class<*>? = null
        private var setBlurRadiusMethod: Method? = null
        private var setCornerRadiusMethod: Method? = null
        private var setVisibleMethod: Method? = null

        fun create(view: View): Drawable? {
            if (!resolvedCreate) {
                resolvedCreate = true
                createMethod = try {
                    ViewRootImpl::class.java.getMethod("createBackgroundBlurDrawable")
                } catch (_: ReflectiveOperationException) {
                    null
                }
            }
            val method = createMethod ?: return null
            val vri = view.viewRootImpl ?: return null
            return try {
                method.invoke(vri) as? Drawable
            } catch (_: ReflectiveOperationException) {
                null
            }
        }

        private fun ensureDrawableMethods(drawable: Drawable) {
            val clazz = drawable.javaClass
            if (resolvedDrawable === clazz) return
            resolvedDrawable = clazz
            try {
                setBlurRadiusMethod = clazz.getMethod("setBlurRadius", Int::class.javaPrimitiveType)
                setCornerRadiusMethod =
                    clazz.getMethod("setCornerRadius", Float::class.javaPrimitiveType)
                setVisibleMethod = clazz.getMethod(
                    "setVisible",
                    Boolean::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                )
            } catch (_: ReflectiveOperationException) {
                setBlurRadiusMethod = null
                setCornerRadiusMethod = null
                setVisibleMethod = null
            }
        }

        fun apply(drawable: Drawable, radiusPx: Int, cornerRadius: Float, visible: Boolean) {
            ensureDrawableMethods(drawable)
            try {
                setBlurRadiusMethod?.invoke(drawable, radiusPx)
                setCornerRadiusMethod?.invoke(drawable, cornerRadius)
                setVisibleMethod?.invoke(drawable, visible, false)
            } catch (_: ReflectiveOperationException) {
                // Hidden API unavailable on this platform build.
            }
        }

        fun setVisible(drawable: Drawable, visible: Boolean) {
            ensureDrawableMethods(drawable)
            try {
                setVisibleMethod?.invoke(drawable, visible, false)
            } catch (_: ReflectiveOperationException) {
                // Ignored.
            }
        }
    }
}
