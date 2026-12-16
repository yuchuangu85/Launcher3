/*
 * Copyright (C) 2023 The Android Open Source Project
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
package com.android.launcher3.taskbar

import android.os.Bundle
import android.os.UserManager
import android.text.SpannableString
import android.text.method.LinkMovementMethod
import android.view.Gravity
import android.view.View
import android.view.View.GONE
import android.view.View.OnAttachStateChangeListener
import android.view.ViewGroup.MarginLayoutParams
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.TextView
import androidx.annotation.IdRes
import androidx.annotation.IntDef
import androidx.annotation.LayoutRes
import androidx.annotation.VisibleForTesting
import androidx.core.view.updateLayoutParams
import com.airbnb.lottie.LottieAnimationView
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.RemoveAnimationSettingsTracker
import com.android.launcher3.Utilities
import com.android.launcher3.taskbar.TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_EDU_OPEN
import com.android.launcher3.taskbar.TaskbarControllers.LoggableTaskbarController
import com.android.launcher3.taskbar.edu.TooltipEduCombinator
import com.android.launcher3.taskbar.edu.TooltipEduCombinator.Companion.MAX_TOOLTIPS_PER_PAGE
import com.android.launcher3.taskbar.edu.TooltipInfo
import com.android.launcher3.taskbar.edu.TooltipsEduPage
import com.android.launcher3.taskbar.edu.TooltipsEduPage.DisplayLocation
import com.android.launcher3.util.OnboardingPrefs.TASKBAR_EDU_TOOLTIP_STEP
import com.android.launcher3.util.OnboardingPrefs.TASKBAR_SEARCH_EDU_SEEN
import com.android.launcher3.util.Preconditions
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.BaseDragLayer
import com.android.quickstep.util.ContextualSearchInvoker
import com.android.quickstep.util.LottieAnimationColorUtils
import com.android.quickstep.util.SystemUiFlagUtils.isLocked
import com.android.systemui.shared.system.QuickStepContract
import com.android.systemui.shared.system.QuickStepContract.SystemUiStateFlags
import com.android.wm.shell.shared.TypefaceUtils
import com.android.wm.shell.shared.TypefaceUtils.FontFamily
import java.io.PrintWriter
import javax.inject.Inject

/** First EDU step for swiping up to show transient Taskbar. */
const val TOOLTIP_STEP_SWIPE = 0
/** Second EDU step for explaining Taskbar functionality when unstashed. */
const val TOOLTIP_STEP_FEATURES = 1
/** Third EDU step for explaining Taskbar pinning. */
const val TOOLTIP_STEP_PINNING = 2

/**
 * EDU is completed.
 *
 * This value should match the maximum count for [TASKBAR_EDU_TOOLTIP_STEP].
 */
const val TOOLTIP_STEP_NONE = 3
/** The base URL for the Privacy Policy that will later be localized. */
private const val PRIVACY_POLICY_BASE_URL = "https://policies.google.com/privacy/embedded?hl="
/** The base URL for the Terms of Service that will later be localized. */
private const val TOS_BASE_URL = "https://policies.google.com/terms?hl="

/** Current step in the tooltip EDU flow. */
@Retention(AnnotationRetention.SOURCE)
@IntDef(TOOLTIP_STEP_SWIPE, TOOLTIP_STEP_FEATURES, TOOLTIP_STEP_PINNING, TOOLTIP_STEP_NONE)
annotation class TaskbarEduTooltipStep

/** Controls stepping through the Taskbar tooltip EDU. */
open class TaskbarEduTooltipController
@Inject
constructor(
    activityContext: ActivityContext,
    private val removeAnimationSettingsTracker: RemoveAnimationSettingsTracker,
) : LoggableTaskbarController {

    protected val activityContext = activityContext as TaskbarActivityContext

    @VisibleForTesting
    /** Indicates whether the search educational tooltip should be shown. */
    var shouldShowSearchEduResolver: () -> Boolean = {
        ContextualSearchInvoker(this.activityContext)
            .runContextualSearchInvocationChecksAndLogFailures()
    }

    open val shouldShowSearchEdu: Boolean
        get() = shouldShowSearchEduResolver.invoke()

    private val isTooltipEnabled: Boolean
        get() {
            return !Utilities.isRunningInTestHarness() &&
                !activityContext.isPhoneMode &&
                !activityContext.isTinyTaskbar &&
                !activityContext.isDesktopFormFactor &&
                !UserManager.isDeviceInDemoMode(activityContext)
        }

    val isTooltipOpen: Boolean
        get() = tooltip?.isOpen ?: false

    val isBeforeTooltipFeaturesStep: Boolean
        get() = isTooltipEnabled && tooltipStep <= TOOLTIP_STEP_FEATURES

    var blockedBySysuiState = false
        private set

    private lateinit var controllers: TaskbarControllers
    private lateinit var taskbarUIState: TaskbarUiState
    private var userUnlocked: Boolean = false

    @VisibleForTesting lateinit var tooltipEduCombinator: TooltipEduCombinator

    // Keep track of whether the user has seen the Search Edu
    @VisibleForTesting
    var userHasSeenSearchEdu: Boolean
        get() {
            return TASKBAR_SEARCH_EDU_SEEN.get(activityContext)
        }
        private set(seen) {
            LauncherPrefs.get(activityContext).put(TASKBAR_SEARCH_EDU_SEEN, seen)
        }

    @TaskbarEduTooltipStep
    var tooltipStep: Int
        get() {
            return TASKBAR_EDU_TOOLTIP_STEP.get(activityContext)
        }
        private set(step) {
            TASKBAR_EDU_TOOLTIP_STEP.set(step, activityContext)
            updateShouldShowEduOnAppLaunch()
        }

    val hasFeaturesEduToShow: Boolean
        get() = tooltipEduCombinator.hasFeaturesEduToShow()

    private var isDestroyed = false

    /** Controls setting the [FLAG_AUTOHIDE_SUSPEND_EDU_OPEN] flag to false on tooltip close */
    private var releaseTaskbarBlock = true

    private var tooltip: TaskbarEduTooltip? = null

    private var waiterForSearchEduAnchor: OnAttachStateChangeListener? = null

    fun init(
        controllers: TaskbarControllers,
        taskbarUiState: TaskbarUiState,
        userUnlocked: Boolean,
    ) {
        this.controllers = controllers
        this.taskbarUIState = taskbarUiState
        this.userUnlocked = userUnlocked

        tooltipEduCombinator =
            TooltipEduCombinator(
                activityContext,
                controllers.taskbarStashController,
                { blockedBySysuiState },
                { shouldShowSearchEdu },
            )
        updateShouldShowEduOnAppLaunch()
        // We want to show the Search Edu right after pinning the taskbar, so we post it here
        activityContext.dragLayer.post { maybeShowSearchEdu() }
    }

    fun onDestroy() {
        isDestroyed = true
        if (waiterForSearchEduAnchor != null) {
            controllers.taskbarViewController.allAppsButtonView.removeOnAttachStateChangeListener(
                waiterForSearchEduAnchor
            )
            waiterForSearchEduAnchor = null
        }
    }

    fun updateStateForSysuiFlags(@SystemUiStateFlags stateFlags: Long) {
        blockedBySysuiState =
            !userUnlocked ||
                isLocked(stateFlags) ||
                (stateFlags and QuickStepContract.SYSUI_STATE_AWAKE == 0L)
        if (blockedBySysuiState) {
            hide()
        }
    }

    /**
     * Should be called whenever [TaskbarUIController], [DeviceProfile] or
     * "taskbar_edu_tooltip_step" counter is changed.
     */
    fun updateShouldShowEduOnAppLaunch() {
        val uiController = controllers.uiController
        if (uiController is LauncherTaskbarUIController) {
            taskbarUIState.showTaskbarEduOnAppLaunch = uiController.shouldShowEduOnAppLaunch()
        }
    }

    private fun handleEduAnimation(animationView: LottieAnimationView) {
        Preconditions.assertTaskbarUiThread()
        if (removeAnimationSettingsTracker.isRemoveAnimationEnabled()) {
            animationView.pauseAnimation()
        } else {
            animationView.setOnClickListener {
                if (animationView.isAnimating) animationView.pauseAnimation()
                else animationView.playAnimation()
            }
        }
    }

    /**
     * Turns off auto play of lottie animations if user has opted to remove animation else attaches
     * click listener to allow user to play or pause animations.
     */
    fun handleEduAnimations(animationViews: List<LottieAnimationView>) {
        Preconditions.assertTaskbarUiThread()
        for (animationView in animationViews) {
            handleEduAnimation(animationView)
        }
    }

    /** Shows swipe EDU tooltip if it is the current [tooltipStep]. */
    fun maybeShowSwipeEdu() {
        showTooltipPage(tooltipEduCombinator.getSwipeEdu())
    }

    /**
     * Shows feature EDU tooltip if this step has not been seen.
     *
     * If [TOOLTIP_STEP_SWIPE] has not been seen at this point, the first step is skipped because a
     * swipe up is necessary to show this step.
     */
    fun maybeShowFeaturesEdu() {
        Preconditions.assertTaskbarUiThread()
        showTooltipPages(tooltipEduCombinator.getFeaturesTooltipsEduPages())
    }

    /**
     * Shows standalone Search EDU tooltip if this EDU has not been seen.
     *
     * We show this standalone edu for users to learn to how to trigger Search from the pinned
     * taskbar
     */
    fun maybeShowSearchEdu() {
        Preconditions.assertTaskbarUiThread()
        if (
            isDestroyed ||
                isTooltipOpen ||
                blockedBySysuiState ||
                activityContext.isDesktopFormFactor
        ) {
            return
        }

        // The EDU tooltip is anchored to all apps button view - wait until the anchor view is
        // attached to a window to show the EDU tooltip.
        val allAppsButton = controllers.taskbarViewController.allAppsButtonView
        if (!allAppsButton.isAttachedToWindow) {
            if (waiterForSearchEduAnchor == null) {
                waiterForSearchEduAnchor =
                    object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) {
                            allAppsButton.removeOnAttachStateChangeListener(this)
                            waiterForSearchEduAnchor = null
                            activityContext.dragLayer.post { maybeShowSearchEdu() }
                        }

                        override fun onViewDetachedFromWindow(v: View) {
                            allAppsButton.removeOnAttachStateChangeListener(this)
                            waiterForSearchEduAnchor = null
                        }
                    }

                allAppsButton.addOnAttachStateChangeListener(waiterForSearchEduAnchor)
            }
            return
        }

        showTooltipPage(tooltipEduCombinator.getSearchEdu())
    }

    /** Closes the current [tooltip]. */
    fun hide() {
        tooltip?.close(true)
    }

    /** Initializes [tooltip] with content from [contentResId]. */
    private fun inflateTooltip(@LayoutRes contentResId: Int): TaskbarEduTooltip {
        val overlayContext = controllers.taskbarOverlayController.requestWindow()
        val tooltip =
            overlayContext.layoutInflater.inflate(
                R.layout.taskbar_edu_tooltip,
                overlayContext.dragLayer,
                false,
            ) as TaskbarEduTooltip

        controllers.taskbarAutohideSuspendController.updateFlag(
            FLAG_AUTOHIDE_SUSPEND_EDU_OPEN,
            true,
        )

        tooltip.onCloseCallback = {
            this.tooltip = null
            if (releaseTaskbarBlock) {
                controllers.taskbarAutohideSuspendController.updateFlag(
                    FLAG_AUTOHIDE_SUSPEND_EDU_OPEN,
                    false,
                )
            }
            controllers.taskbarStashController.updateAndAnimateTransientTaskbar(true)
        }
        tooltip.accessibilityDelegate = createAccessibilityDelegate()

        overlayContext.layoutInflater.inflate(contentResId, tooltip.content, true)
        this.tooltip = tooltip
        return tooltip
    }

    private fun createAccessibilityDelegate() =
        object : View.AccessibilityDelegate() {
            override fun performAccessibilityAction(
                host: View,
                action: Int,
                args: Bundle?,
            ): Boolean {
                if (action == R.id.close) {
                    hide()
                    return true
                }
                return super.performAccessibilityAction(host, action, args)
            }

            override fun onPopulateAccessibilityEvent(host: View, event: AccessibilityEvent) {
                super.onPopulateAccessibilityEvent(host, event)
                if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                    event.text.add(host.context?.getText(R.string.taskbar_edu_a11y_title))
                }
            }

            override fun onInitializeAccessibilityNodeInfo(
                host: View,
                info: AccessibilityNodeInfo,
            ) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.addAction(
                    AccessibilityNodeInfo.AccessibilityAction(
                        R.id.close,
                        host.context?.getText(R.string.taskbar_edu_close),
                    )
                )
            }
        }

    override fun dumpLogs(prefix: String?, pw: PrintWriter?) {
        pw?.println(prefix + "TaskbarEduTooltipController:")
        pw?.println("$prefix\tisTooltipEnabled=$isTooltipEnabled")
        pw?.println("$prefix\tisOpen=$isTooltipOpen")
        pw?.println("$prefix\ttooltipStep=$tooltipStep")
        tooltipEduCombinator.dumpLogs(prefix, pw)
    }

    /** Shows tooltips pages, binding the action button to show the next page. */
    private fun showTooltipPages(tooltipPages: List<TooltipsEduPage>? = null, index: Int = 0) {
        if (tooltipPages.isNullOrEmpty()) return
        showTooltipPage(tooltipPages[index]) { tooltipView ->
            val hasMorePages = index < tooltipPages.size - 1
            tooltipView.closeControllingTaskbar(closeTaskbar = !hasMorePages)
            if (hasMorePages) {
                showTooltipPages(tooltipPages, index + 1)
            }
        }
    }

    /** Closes tooltip, but can leave the taskbar in locked un-stashed state. */
    private fun TaskbarEduTooltip.closeControllingTaskbar(closeTaskbar: Boolean) {
        releaseTaskbarBlock = closeTaskbar
        close(true)
        releaseTaskbarBlock = true
    }

    /**
     * Shows tooltip single page, using provided [onActionButtonClick] as an action button listener.
     */
    private fun showTooltipPage(
        tooltipPage: TooltipsEduPage? = null,
        onActionButtonClick: ((TaskbarEduTooltip) -> Unit)? = null,
    ) {
        val tooltipInfos = tooltipPage?.tooltips ?: return
        val tooltipsCount = tooltipInfos.size
        if (tooltipsCount !in 1..MAX_TOOLTIPS_PER_PAGE) {
            throw IllegalStateException(
                "Invalid tooltips count: $tooltipsCount, should be in" +
                    " range  of 1 to $MAX_TOOLTIPS_PER_PAGE"
            )
        }
        val tooltipView =
            if (tooltipsCount == 1) {
                inflateTooltip(R.layout.taskbar_edu_standalone)
            } else {
                inflateTooltip(R.layout.taskbar_edu_multipane)
            }
        tooltipView.run {
            Preconditions.assertTaskbarUiThread()
            allowTouchDismissal = tooltipPage.canBeSkipped
            bindTitle(tooltipPage)
            bindActionButton(tooltipPage, onActionButtonClick)
            bindTooltips(tooltipInfos)
            adjustTooltipDisplayLocation(tooltipPage)
            show()
        }
    }

    private fun View.bindTitle(tooltipPage: TooltipsEduPage) {
        val tooltipPageTitle: TextView = requireViewById(R.id.taskbar_edu_title)
        TypefaceUtils.setTypeface(tooltipPageTitle, FontFamily.GSF_HEADLINE_SMALL_EMPHASIZED)
        tooltipPageTitle.text = tooltipPage.title
    }

    private fun TaskbarEduTooltip.bindActionButton(
        tooltipPage: TooltipsEduPage,
        onActionButtonClick: ((TaskbarEduTooltip) -> Unit)? = null,
    ) {
        findViewById<Button>(R.id.action_button)?.let { actionButton ->
            val buttonText = tooltipPage.actionButton
            if (buttonText != null) {
                actionButton.text = buttonText
                actionButton.setOnClickListener { onActionButtonClick?.invoke(this) }
            } else {
                actionButton.visibility = GONE
            }
        }
    }

    private fun View.bindTooltips(tooltipInfos: List<TooltipInfo>) {
        tooltipInfos.forEachIndexed { index, tooltipInfo ->
            bindTooltipInfo(
                tooltipInfo,
                TOOLTIP_ANIMATION_IDS[index],
                TOOLTIP_DESCRIPTION_IDS[index],
            )
        }
        if (tooltipInfos.size < MAX_TOOLTIPS_PER_PAGE) {
            // If there are fewer tooltips than the maximum allowed, hide the unused tooltip views.
            findViewById<View>(R.id.tooltip_2_group)?.visibility = GONE
        }
    }

    private fun View.bindTooltipInfo(
        tooltipInfo: TooltipInfo,
        @IdRes lottieAnimationViewId: Int,
        @IdRes descriptionViewResId: Int,
    ) {
        val tooltipAnimation = requireViewById<LottieAnimationView>(lottieAnimationViewId)
        tooltipAnimation.contentDescription = tooltipInfo.animationDescription
        tooltipAnimation.applyDynamicColors()
        tooltipAnimation.setAnimation(tooltipInfo.animationResId)
        handleEduAnimation(tooltipAnimation)

        val eduDescription: TextView = requireViewById(descriptionViewResId)
        if (tooltipInfo.message.isNullOrBlank()) {
            eduDescription.visibility = GONE
        } else {
            TypefaceUtils.setTypeface(eduDescription, FontFamily.GSF_BODY_MEDIUM)
            eduDescription.text = tooltipInfo.message
            // Set a movement method only if the text is a SpannableString
            if (tooltipInfo.message is SpannableString) {
                eduDescription.movementMethod = LinkMovementMethod.getInstance()
            } else {
                eduDescription.movementMethod = null
            }
        }
    }

    private fun TaskbarEduTooltip.adjustTooltipDisplayLocation(tooltipPage: TooltipsEduPage) {
        val widthDimenResId =
            when (tooltipPage.tooltips.size) {
                1 -> R.dimen.taskbar_edu_features_tooltip_width_with_one_feature
                2 -> R.dimen.taskbar_edu_features_tooltip_width_with_two_features
                3 -> R.dimen.taskbar_edu_features_tooltip_width_with_three_features
                else -> throw IllegalArgumentException("Unsupported tooltips count")
            }
        val location = tooltipPage.location
        updateLayoutParams<MarginLayoutParams> {
            if (activityContext.isTransientTaskbar && location != DisplayLocation.TASKBAR_HANDLE) {
                bottomMargin += activityContext.deviceProfile.taskbarProfile.height
            }
            width = resources.getDimensionPixelSize(widthDimenResId)
        }
        if (location == DisplayLocation.SEARCH_DIVIDER || location == DisplayLocation.SEARCH_ICON) {
            updateLayoutParams<BaseDragLayer.LayoutParams> {
                marginStart = 0
                gravity = Gravity.BOTTOM
            }
            if (location == DisplayLocation.SEARCH_DIVIDER) {
                // Calculate shift to align with the taskbar divider
                val taskbarDividerView = controllers.taskbarViewController.taskbarDividerView
                val dividerLocation = taskbarDividerView.x + taskbarDividerView.width / 2
                x = dividerLocation - layoutParams.width / 2
            }

            if (location == DisplayLocation.SEARCH_ICON) {
                // Calculate shift to align with the all apps (search icon) button
                val allAppsButtonView = controllers.taskbarViewController.allAppsButtonView
                if (allAppsButtonView != null) {
                    val allAppsIconLocation = allAppsButtonView.x + allAppsButtonView.width / 2
                    x = allAppsIconLocation - layoutParams.width / 2
                }
            }
        }
    }

    companion object {

        /** Id's of tooltip animation views. */
        private val TOOLTIP_ANIMATION_IDS =
            listOf(R.id.tooltip_0_animation, R.id.tooltip_1_animation, R.id.tooltip_2_animation)

        /** Id's of tooltip description views. */
        private val TOOLTIP_DESCRIPTION_IDS =
            listOf(
                R.id.tooltip_0_description,
                R.id.tooltip_1_description,
                R.id.tooltip_2_description,
            )

        @JvmStatic
        fun newInstance(activityContext: ActivityContext): TaskbarEduTooltipController =
            activityContext.activityComponent.createTaskbarEduTooltipController()
    }
}

/** Maps the Lottie color tokens to their corresponding dynamic colors. */
private val TOKENS_TO_DYNAMIC_COLORS =
    mapOf(
        ".primary" to R.color.materialColorPrimary,
        ".secondary" to R.color.materialColorSecondary,
        ".tertiary" to R.color.materialColorTertiary,
        ".onSurface" to R.color.materialColorOnSurface,
        ".onSurfaceVariant" to R.color.materialColorOnSurfaceVariant,
        ".onPrimary" to R.color.materialColorOnPrimary,
        ".onTertiary" to R.color.materialColorSurfaceContainer, // b/394336837#comment19
        ".outline" to R.color.materialColorOutline,
        ".outlineVariant" to R.color.materialColorOutlineVariant,
        ".inversePrimary" to R.color.materialColorInversePrimary,
        ".inverseSurface" to R.color.materialColorInverseSurface,
        ".secondaryContainer" to R.color.materialColorSecondaryContainer,
        ".onSecondaryContainer" to R.color.materialColorOnSecondaryContainer,
        ".scLow" to R.color.materialColorSurfaceContainerLow,
        ".brandA" to R.color.customColorBrandA,
        ".brandB" to R.color.customColorBrandB,
        ".brandC" to R.color.customColorBrandC,
        ".brandD" to R.color.customColorBrandD,
    )

private fun LottieAnimationView.applyDynamicColors() {
    Preconditions.assertTaskbarUiThread()
    LottieAnimationColorUtils.updateToColorResources(this, TOKENS_TO_DYNAMIC_COLORS, context.theme)
}
