/*
 * Copyright (C) 2009 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.launcher3.widget

import android.animation.Animator
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Rect
import android.os.Parcelable
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import android.util.SparseArray
import android.util.SparseBooleanArray
import android.view.InputDevice
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.View.OnLongClickListener
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.AdapterView
import android.widget.Advanceable
import android.widget.RemoteViews
import androidx.annotation.UiThread
import androidx.core.view.descendants
import com.android.internal.widget.remotecompose.player.RemoteComposePlayer
import com.android.launcher3.CheckLongPressHelper
import com.android.launcher3.Flags
import com.android.launcher3.R.attr
import com.android.launcher3.R.dimen
import com.android.launcher3.R.drawable
import com.android.launcher3.R.layout
import com.android.launcher3.Reorderable
import com.android.launcher3.dragndrop.DraggableView
import com.android.launcher3.popup.Poppable
import com.android.launcher3.popup.PoppableType
import com.android.launcher3.touch.CustomEventsTouchHandler
import com.android.launcher3.touch.CustomTouchDelegate
import com.android.launcher3.touch.WorkspaceWidgetCustomActionsListener
import com.android.launcher3.util.Executors
import com.android.launcher3.util.MultiTranslateDelegate
import com.android.launcher3.util.Themes
import com.android.launcher3.util.TouchUtil
import com.android.launcher3.util.ViewEx.OutlineProvider
import com.android.launcher3.util.ViewEx.captureSnapshotAsDrawable
import com.android.launcher3.util.WeakDroppableExecutor
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.BaseDragLayer.TouchCompleteListener
import com.android.launcher3.views.UpdateDeferrableView
import com.android.launcher3.widget.LauncherAppWidgetHostView.Companion.UPDATE_LOCK_TIMEOUT_MILLIS
import com.android.launcher3.widget.util.WidgetAnimations
import javax.inject.Inject

/** {@inheritDoc} */
open class LauncherAppWidgetHostView(context: Context) :
    AppWidgetHostView(context),
    TouchCompleteListener,
    OnLongClickListener,
    UpdateDeferrableView,
    Poppable,
    CustomTouchDelegate,
    DraggableView,
    Reorderable {

    @JvmField
    protected val activityContext: ActivityContext = ActivityContext.lookupContext(context)
    private val focusRectOutsets =
        context.resources.getDimensionPixelSize(dimen.focus_rect_widget_outsets)

    private val longPressHelper = CheckLongPressHelper(this, this)
    override val customTouchHandler = CustomEventsTouchHandler(this, { true }, { false })

    /** Returns the corner radius currently enforced, in pixels. */
    val enforcedCornerRadius = RoundedCornerEnforcement.computeEnforcedRadius(getContext())
    private val enforcedRectangle = Rect()
    private val cornerRadiusEnforcementOutline =
        fixedRectOutlineProvider(enforcedRectangle, enforcedCornerRadius)

    override val translateDelegate: MultiTranslateDelegate = MultiTranslateDelegate(this)

    private var isScrollable = false
    private var mIsAttachedToWindow = false
    private var isAutoAdvanceRegistered = false
    private var autoAdvanceRunnable: Runnable? = null

    private var reapplyOnResumeUpdates = false
    private var deferUpdatesUntilMillis: Long = 0
    var lastRemoteViews: RemoteViews? = null
        private set

    private var widgetTransitionAnimation: Animator? = null
    private var playedWidgetLoadedAnim = false

    private var trackingWidgetUpdate = false

    private var isLastTouchFromMouse = false

    var isCornerRadiusEnforced = false
        private set

    private var shouldDelayChildPressedState = false

    /**
     * The scaleX and scaleY value such that the widget fits within its cellspans, scaleX = scaleY.
     */
    override var reorderBounceScale: Float = 1f
        set(scale) {
            field = scale
            updateScale()
        }

    var scaleToFit: Float = 1f
        set(scale) {
            field = scale
            updateScale()
        }

    private var childrenFocused = false
    private var disableSetPadding = false

    init {
        val droppableExecutor = WeakDroppableExecutor(Executors.THREAD_POOL_EXECUTOR)
        activityContext.closeOnDestroy { droppableExecutor.dropAll() }
        setExecutor(droppableExecutor)

        if (Flags.enableCursorDrivenWorkflows()) {
            customActionsListener = WorkspaceWidgetCustomActionsListener
        }
        setAccessibilityDelegate(activityContext.getAccessibilityDelegate())
        setBackgroundResource(drawable.widget_internal_focus_bg)
        setDefaultFocusHighlightEnabled(false)
        setClipToOutline(true)

        if (Themes.getAttrBoolean(context, attr.isWorkspaceDarkText)) {
            setOnLightBackground(true)
        }
    }

    override fun onLongClick(view: View): Boolean {
        beforeDragStart()
        view.performLongClick()
        return true
    }

    override fun setAppWidget(appWidgetId: Int, info: AppWidgetProviderInfo?) {
        // Prevent default padding being set on the view based on provider info. Launcher manages
        // its own widget spacing
        disableSetPadding = true
        super.setAppWidget(appWidgetId, info)
        disableSetPadding = false
        if (!trackingWidgetUpdate && appWidgetId != INVALID_APPWIDGET_ID) {
            trackingWidgetUpdate = true
            Trace.beginAsyncSection(TRACE_METHOD_NAME + info?.provider, appWidgetId)
            Log.i(TAG, "App widget created with id: $appWidgetId")
        }
    }

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        if (trackingWidgetUpdate && remoteViews != null) {
            Log.i(TAG, "App widget with id: $appWidgetId loaded")
            Trace.endAsyncSection(TRACE_METHOD_NAME + appWidgetInfo.provider, appWidgetId)
            trackingWidgetUpdate = false
        }
        lastRemoteViews = remoteViews
        reapplyOnResumeUpdates = isDeferringUpdates()
        if (reapplyOnResumeUpdates) return

        super.updateAppWidget(remoteViews)

        // The provider info or the views might have changed.
        checkIfAutoAdvance()
    }

    override fun onViewAdded(child: View) {
        super.onViewAdded(child)
        reapplyOnResumeUpdates = reapplyOnResumeUpdates or isDeferringUpdates()
    }

    override fun onViewRemoved(child: View?) {
        super.onViewRemoved(child)
        reapplyOnResumeUpdates = reapplyOnResumeUpdates or isDeferringUpdates()
    }

    override fun prepareView(newView: View) {
        super.prepareView(newView)
        if (
            Flags.enableSeamlessWidgetTransition() &&
                getChildCount() > 0 &&
                getWidth() > 0 &&
                getHeight() > 0 &&
                lastRemoteViews != null &&
                !playedWidgetLoadedAnim
        ) {
            playedWidgetLoadedAnim = true
            val snapshot =
                this.captureSnapshotAsDrawable("WidgetUpdateSnapshot", getWidth(), getHeight())
            newView.setAlpha(0f)
            newView.setScaleX(0.8f)
            newView.setScaleY(0.8f)

            widgetTransitionAnimation =
                WidgetAnimations.animateCrossFadeToNewWidget(this, newView, snapshot) {
                    widgetTransitionAnimation = null
                }
        }
    }

    /**
     * Returns true if the application of [RemoteViews] through [.updateAppWidget] are currently
     * being deferred.
     *
     * @see setUpdatesDeferred
     */
    private fun isDeferringUpdates() = SystemClock.uptimeMillis() < deferUpdatesUntilMillis

    /**
     * Begin deferring the application of any [RemoteViews] updates made through [updateAppWidget]
     * until deferring has been stopped or the next [updateAppWidget] call after
     * [UPDATE_LOCK_TIMEOUT_MILLIS] have elapsed.
     */
    override fun setUpdatesDeferred(isDeferred: Boolean) {
        if (isDeferred) {
            deferUpdatesUntilMillis = SystemClock.uptimeMillis() + UPDATE_LOCK_TIMEOUT_MILLIS
        } else {
            deferUpdatesUntilMillis = 0
            if (reapplyOnResumeUpdates) {
                updateAppWidget(this.lastRemoteViews)
            }
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (Flags.enableCursorDrivenWorkflows()) {
            isLastTouchFromMouse = ev.isFromSource(InputDevice.SOURCE_MOUSE)
        }
        if (ev.getAction() == MotionEvent.ACTION_DOWN) {
            val dragLayer = activityContext.getDragLayer()
            if (isScrollable) {
                dragLayer.requestDisallowInterceptTouchEvent(true)
            }
            dragLayer.setTouchCompleteListener(this)
        }
        if (Flags.enableCursorDrivenWorkflows()) {
            onDelegateTouchEvent(ev)
            // Intercept right clicks to prevent them from reaching child views and triggering
            // click actions. Drag gestures are handled at the DragLayer level once drag starts.
            return TouchUtil.isMouseRightClickDownOrMove(ev)
        }
        longPressHelper.onTouchEvent(ev)
        return longPressHelper.hasPerformedLongPress()
    }

    override fun requestDisallowInterceptTouchEvent(disallow: Boolean) {
        // Prevent interactive child views from locking touch interception during mouse
        // interactions, allowing parent layers to monitor and intercept mouse gestures for drag.
        if (Flags.enableCursorDrivenWorkflows() && isLastTouchFromMouse && disallow) {
            return
        }
        super.requestDisallowInterceptTouchEvent(disallow)
    }

    /** Called before a drag operation begins. */
    fun beforeDragStart() {
        // If the widget is scrollable, this reverses the disallowInterceptTouchEvent request
        // made during ACTION_DOWN, allowing the DragLayer to properly take over the touch stream.
        if (isScrollable) {
            activityContext.getDragLayer().requestDisallowInterceptTouchEvent(false)
        }
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (Flags.enableCursorDrivenWorkflows()) {
            return onDelegateTouchEvent(ev)
        }
        longPressHelper.onTouchEvent(ev)
        // We want to keep receiving though events to be able to cancel long press on ACTION_UP
        return true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mIsAttachedToWindow = true
        checkIfAutoAdvance()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()

        // We can't directly use isAttachedToWindow() here, as this is called before the internal
        // state is updated. So isAttachedToWindow() will return true until next frame.
        mIsAttachedToWindow = false
        checkIfAutoAdvance()
        widgetTransitionAnimation?.cancel()
    }

    override fun cancelLongPress() {
        super.cancelLongPress()
        if (!Flags.enableCursorDrivenWorkflows()) {
            longPressHelper.cancelLongPress()
        }
    }

    override fun getFocusedRect(r: Rect) {
        super.getFocusedRect(r)
        // Outset to a larger rect for drawing a padding between focus outline and widget
        r.inset(focusRectOutsets, focusRectOutsets)
    }

    override fun onTouchComplete() {
        if (!Flags.enableCursorDrivenWorkflows() && !longPressHelper.hasPerformedLongPress()) {
            // If a long press has been performed, we don't want to clear the record of that since
            // we still may be receiving a touch up which we want to intercept
            longPressHelper.cancelLongPress()
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        try {
            super.onLayout(changed, left, top, right, bottom)
        } catch (_: RuntimeException) {
            post { switchToErrorView() }
        }

        enforceRoundedCorners()
        isScrollable =
            descendants.any {
                if (it is AdapterView<*>) return@any true
                if (it is RemoteComposePlayer) return@any it.isVerticallyScrollable()
                return@any false
            }
        customTouchHandler.isScrollable = isScrollable
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.setClassName(javaClass.getName())
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        maybeRegisterAutoAdvance()
    }

    private fun checkIfAutoAdvance() {
        var isAutoAdvance = false
        val target = getAdvanceable()
        if (target != null) {
            isAutoAdvance = true
            target.fyiWillBeAdvancedByHostKThx()
        }

        val wasAutoAdvance = sAutoAdvanceWidgetIds.indexOfKey(getAppWidgetId()) >= 0
        if (isAutoAdvance != wasAutoAdvance) {
            if (isAutoAdvance) {
                sAutoAdvanceWidgetIds.put(getAppWidgetId(), true)
            } else {
                sAutoAdvanceWidgetIds.delete(getAppWidgetId())
            }
            maybeRegisterAutoAdvance()
        }
    }

    private fun getAdvanceable(): Advanceable? {
        val info = getAppWidgetInfo()
        if (info == null || info.autoAdvanceViewId == NO_ID || !mIsAttachedToWindow) {
            return null
        }
        val v = findViewById<View?>(info.autoAdvanceViewId)
        return if (v is Advanceable) v as Advanceable else null
    }

    private fun maybeRegisterAutoAdvance() {
        val handler = getHandler()
        val shouldRegisterAutoAdvance =
            getWindowVisibility() == VISIBLE &&
                handler != null &&
                (sAutoAdvanceWidgetIds.indexOfKey(getAppWidgetId()) >= 0)
        if (shouldRegisterAutoAdvance != isAutoAdvanceRegistered) {
            isAutoAdvanceRegistered = shouldRegisterAutoAdvance
            if (autoAdvanceRunnable == null) {
                autoAdvanceRunnable = Runnable { runAutoAdvance() }
            }

            handler.removeCallbacks(autoAdvanceRunnable!!)
            scheduleNextAdvance()
        }
    }

    private fun scheduleNextAdvance() {
        if (!isAutoAdvanceRegistered) {
            return
        }
        val now = SystemClock.uptimeMillis()
        val advanceTime: Long =
            now +
                (ADVANCE_INTERVAL - (now % ADVANCE_INTERVAL)) +
                ADVANCE_STAGGER * sAutoAdvanceWidgetIds.indexOfKey(getAppWidgetId())
        val handler = getHandler()
        if (handler != null) {
            handler.postAtTime(autoAdvanceRunnable!!, advanceTime)
        }
    }

    private fun runAutoAdvance() {
        val target = getAdvanceable()
        if (target != null) {
            target.advance()
        }
        scheduleNextAdvance()
    }

    override fun getPoppableType(): PoppableType = PoppableType.WIDGET

    override fun dispatchRestoreInstanceState(container: SparseArray<Parcelable?>?) {
        try {
            super.dispatchRestoreInstanceState(container)
        } catch (e: Exception) {
            Log.i(TAG, "Exception: " + e)
        }
    }

    override fun getErrorView(): View? =
        LayoutInflater.from(context).inflate(layout.appwidget_error, this, false)

    fun setShouldDelayChildPressedState(v: Boolean) {
        shouldDelayChildPressedState = v
    }

    override fun shouldDelayChildPressedState(): Boolean = shouldDelayChildPressedState

    /**
     * Fall back to error layout instead of showing widget.
     *
     * Update the widget with 0 Layout id, to reset the view to error view.
     */
    fun switchToErrorView() =
        updateAppWidget(
            appWidgetInfo?.provider?.packageName?.let {
                runCatching { RemoteViews(it, 0) }.getOrNull()
            } ?: RemoteViews(context.packageName, 0)
        )

    @UiThread
    private fun resetRoundedCorners() {
        setOutlineProvider(VIEW_OUTLINE_PROVIDER)
        isCornerRadiusEnforced = false
    }

    @UiThread
    private fun enforceRoundedCorners() {
        if (enforcedCornerRadius <= 0) {
            resetRoundedCorners()
            return
        }
        val background = RoundedCornerEnforcement.findBackground(this)
        if (background == null || RoundedCornerEnforcement.hasAppWidgetOptedOut(background)) {
            resetRoundedCorners()
            return
        }
        RoundedCornerEnforcement.computeRoundedRectangle(this, background, enforcedRectangle)
        setOutlineProvider(cornerRadiusEnforcementOutline)
        isCornerRadiusEnforced = true
        invalidateOutline()
    }

    override fun getDescendantFocusability(): Int =
        if (childrenFocused) FOCUS_BEFORE_DESCENDANTS else FOCUS_BLOCK_DESCENDANTS

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (
            childrenFocused &&
                event.keyCode == KeyEvent.KEYCODE_ESCAPE &&
                event.action == KeyEvent.ACTION_UP
        ) {
            childrenFocused = false
            requestFocus()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!childrenFocused && keyCode == KeyEvent.KEYCODE_ENTER) {
            event.startTracking()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (event.isTracking()) {
            if (!childrenFocused && keyCode == KeyEvent.KEYCODE_ENTER) {
                childrenFocused = true
                val focusableChildren = getFocusables(FOCUS_FORWARD)
                focusableChildren.remove(this)
                val childrenCount = focusableChildren.size
                when (childrenCount) {
                    0 -> childrenFocused = false
                    1 -> {
                        focusableChildren.get(0)!!.performClick()
                        childrenFocused = false
                        return true
                    }

                    else -> {
                        focusableChildren.get(0)!!.requestFocus()
                        return true
                    }
                }
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        if (gainFocus) {
            childrenFocused = false
            dispatchChildFocus(false)
        }
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
    }

    override fun requestChildFocus(child: View?, focused: View?) {
        super.requestChildFocus(child, focused)
        dispatchChildFocus(childrenFocused && focused != null)
        if (focused != null) {
            focused.setFocusableInTouchMode(false)
        }
    }

    override fun clearChildFocus(child: View?) {
        super.clearChildFocus(child)
        dispatchChildFocus(false)
    }

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
        if (!disableSetPadding) {
            super.setPadding(left, top, right, bottom)
        }
    }

    override fun dispatchUnhandledMove(focused: View?, direction: Int): Boolean = childrenFocused

    /** The host view's background changes when selected, to indicate the focus is inside. */
    private fun dispatchChildFocus(childIsFocused: Boolean) = setSelected(childIsFocused)

    private fun updateScale() {
        Log.d(TAG, "updateScale - [fitScale,bounceScale]: [$scaleToFit,$reorderBounceScale]")
        super.setScaleX(scaleToFit * reorderBounceScale)
        super.setScaleY(scaleToFit * reorderBounceScale)
    }

    override fun getViewType(): Int = DraggableView.DRAGGABLE_WIDGET

    override fun getWorkspaceVisualDragBounds(bounds: Rect) {
        val width = (getMeasuredWidth() * scaleToFit).toInt()
        val height = (getMeasuredHeight() * scaleToFit).toInt()
        bounds.set(0, 0, width, height)
    }

    /** Factory to create a new instance of LauncherAppWidgetHostView */
    open class Factory @Inject constructor() {
        /** Create a new widget view */
        open fun createView(context: Context): LauncherAppWidgetHostView {
            return LauncherAppWidgetHostView(context)
        }
    }

    companion object {
        private const val TAG = "LauncherAppWidgetHostView"

        // Related to the auto-advancing of widgets
        private const val ADVANCE_INTERVAL: Long = 20000
        private const val ADVANCE_STAGGER: Long = 250

        // Maintains a list of widget ids which are supposed to be auto advanced.
        private val sAutoAdvanceWidgetIds = SparseBooleanArray()

        // Maximum duration for which updates can be deferred.
        private const val UPDATE_LOCK_TIMEOUT_MILLIS: Long = 1000

        private const val TRACE_METHOD_NAME = "appwidget load-widget "

        private val VIEW_OUTLINE_PROVIDER = OutlineProvider {
            // Since ShortcutAndWidgetContainer sets clipChildren to false, we should
            // restrict the outline to be the view bounds, otherwise widgets might draw
            // themselves outside the launcher view. Setting alpha to 0 to match the
            // previous behavior.
            it.setRect(0, 0, getWidth(), getHeight())
            it.setAlpha(.0f)
        }

        private fun fixedRectOutlineProvider(rect: Rect, radius: Float) = OutlineProvider {
            if (rect.isEmpty || radius <= 0) it.setEmpty() else it.setRoundRect(rect, radius)
        }
    }
}
