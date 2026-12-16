/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.quickstep.util

import android.app.ActivityManager
import android.app.WindowConfiguration
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.view.SurfaceControl
import android.view.WindowManager
import android.view.WindowManager.TRANSIT_CLOSE
import android.view.WindowManager.TRANSIT_TO_BACK
import android.window.IRemoteTransitionFinishedCallback
import android.window.TransitionInfo
import android.window.TransitionInfo.Change
import android.window.TransitionInfo.FLAG_IN_TASK_WITH_EMBEDDED_ACTIVITY
import android.window.WindowContainerToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.R
import com.android.launcher3.uioverrides.QuickstepLauncher
import com.android.systemui.shared.system.QuickStepContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.atLeastOnce
import org.mockito.junit.MockitoJUnit
import org.mockito.junit.MockitoRule
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class CrossDisplayMoveTransitionTest {
    private val LAUNCHING_TRANSITION_DURATION_MS = 500L
    private val UNLAUNCHING_TRANSITION_DURATION_MS = 250L

    @get:Rule val mockitoRule: MockitoRule = MockitoJUnit.rule()

    private val mockLauncher = mock<QuickstepLauncher>()
    private val mockTransaction = mock<SurfaceControl.Transaction>()
    private val mockFinishCallback = mock<IRemoteTransitionFinishedCallback>()

    private inner class TransitionInfoBuilder(
        type: Int = WindowManager.TRANSIT_NONE,
        flags: Int = 0,
    ) {
        private val info: TransitionInfo = TransitionInfo(type, flags)
        private var srcDisplayId: Int = 0
        private var dstDisplayId: Int = 1

        var srcRoot: TransitionInfo.Root? = null
            private set

        var dstRoot: TransitionInfo.Root? = null
            private set

        var crossDisplayTask: Change? = null
            private set

        var crossDisplayTaskHasSnapshot: Boolean = false
            private set

        var launcherChange: Change? = null
            private set

        fun setDisplayDirectionality(src: Int, dst: Int): TransitionInfoBuilder {
            srcDisplayId = src
            dstDisplayId = dst
            return this
        }

        private fun addChange(
            container: WindowContainerToken? = null,
            leash: SurfaceControl = mock<SurfaceControl>(),
            config: (Change) -> Unit,
        ): Change {
            val change = TransitionInfo.Change(container, leash)
            config(change)
            info.addChange(change)
            return change
        }

        private fun addCrossDisplayTaskChange(
            hasSnapshot: Boolean = true,
            taskContainer: WindowContainerToken? = mock(),
        ): Change =
            addChange(taskContainer) { change ->
                val taskInfo = ActivityManager.RunningTaskInfo()
                taskInfo.topActivity = ComponentName("app.pkg", "App")
                change.taskInfo = taskInfo
                change.setDisplayId(srcDisplayId, dstDisplayId)
                if (hasSnapshot) {
                    change.setSnapshot(mock(), /* luma= */ 0f)
                }
            }

        private fun addClosingActivityEmbeddingChange(
            parent: Change,
            leash: SurfaceControl,
            mode: Int,
        ): Change =
            addChange(leash = leash) { change ->
                change.mode = mode
                change.flags = FLAG_IN_TASK_WITH_EMBEDDED_ACTIVITY
                change.parent = parent.getContainer()
            }

        fun addRoot(isSrc: Boolean): TransitionInfoBuilder {
            val displayId = if (isSrc) srcDisplayId else dstDisplayId
            val leash = mock<SurfaceControl>()
            val root = TransitionInfo.Root(displayId, leash, 0 /* offsetLeft */, 0 /* offsetTop */)
            if (isSrc) {
                srcRoot = root
            } else {
                dstRoot = root
            }
            info.addRoot(root)
            return this
        }

        fun addCrossDisplayTask(hasSnapshot: Boolean = true): TransitionInfoBuilder {
            crossDisplayTaskHasSnapshot = hasSnapshot
            crossDisplayTask = addCrossDisplayTaskChange(hasSnapshot)
            return this
        }

        fun addCrossDisplayActivityEmbeddingTask(
            hasSnapshot: Boolean = true,
            taskContainer: WindowContainerToken? = mock(),
            activityEmbeddingLeash: SurfaceControl = mock(),
            activityEmbeddingTransitMode: Int = TRANSIT_CLOSE,
        ): TransitionInfoBuilder {
            crossDisplayTaskHasSnapshot = hasSnapshot
            val taskChange = addCrossDisplayTaskChange(hasSnapshot, taskContainer)
            crossDisplayTask = taskChange
            addClosingActivityEmbeddingChange(
                parent = taskChange,
                leash = activityEmbeddingLeash,
                mode = activityEmbeddingTransitMode,
            )
            return this
        }

        fun addOpeningActivityEmbeddingChange(
            parent: Change,
            leash: SurfaceControl = mock<SurfaceControl>(),
            mode: Int = WindowManager.TRANSIT_OPEN,
            endRelOffsetX: Int = 0,
            endRelOffsetY: Int = 0,
            endAbsBounds: Rect = Rect(0, 0, 0, 0),
        ): Change =
            addChange(leash = leash) { change ->
                change.mode = mode
                change.flags = FLAG_IN_TASK_WITH_EMBEDDED_ACTIVITY
                change.parent = parent.getContainer()
                change.setEndRelOffset(endRelOffsetX, endRelOffsetY)
                change.setEndAbsBounds(endAbsBounds)
            }

        fun addGenericTask(mode: Int): Change {
            return addChange { change ->
                change.mode = mode
                val taskInfo = ActivityManager.RunningTaskInfo()
                taskInfo.topActivity = ComponentName("com.generic", "GenericActivity")
                change.taskInfo = taskInfo
            }
        }

        fun addLauncherChange(mode: Int = WindowManager.TRANSIT_TO_FRONT): TransitionInfoBuilder {
            launcherChange = addChange { change ->
                val taskInfo: ActivityManager.RunningTaskInfo = mock()
                val componentName = mockLauncher.componentName
                whenever(taskInfo.topActivity).thenReturn(componentName)
                whenever(taskInfo.activityType).thenReturn(WindowConfiguration.ACTIVITY_TYPE_HOME)
                change.taskInfo = taskInfo
                change.mode = mode
            }
            return this
        }

        fun build(): TransitionInfo = info
    }

    @Test
    fun isCrossDisplayMove_withEmptyInfo_returnsFalse() {
        val info = TransitionInfoBuilder().build()
        assertFalse(CrossDisplayMoveTransition.isCrossDisplayMove(info))
    }

    @Test
    fun isCrossDisplayMove_withCrossDisplayTask_returnsTrue() {
        val info = TransitionInfoBuilder().addCrossDisplayTask().build()
        assertTrue(CrossDisplayMoveTransition.isCrossDisplayMove(info))
    }

    @Test
    fun startAnimation_withEmptyInfo_doesNotCrash() {
        val info = TransitionInfoBuilder().build()
        CrossDisplayMoveTransition.startCrossDisplayMoveAnimation(
            mockLauncher,
            LAUNCHING_TRANSITION_DURATION_MS,
            UNLAUNCHING_TRANSITION_DURATION_MS,
            info,
            mockTransaction,
            mockFinishCallback,
        )
        // No crash is a pass
    }

    private fun assertValidMoveInfo(
        builder: TransitionInfoBuilder,
        moveInfo: CrossDisplayMoveTransitionInfo?,
    ) {
        assertNotNull(moveInfo)
        moveInfo!!

        val crossDisplayTask = builder.crossDisplayTask
        assertNotNull(crossDisplayTask)
        assertEquals(crossDisplayTask!!.startDisplayId, moveInfo.srcDisplayId)
        assertEquals(crossDisplayTask.endDisplayId, moveInfo.dstDisplayId)
        assertEquals(builder.crossDisplayTask, moveInfo.taskMovingBetweenDisplays)
        assertEquals(builder.srcRoot, moveInfo.srcRoot)
        assertEquals(builder.dstRoot, moveInfo.dstRoot)
        assertEquals(builder.launcherChange, moveInfo.launcherToFront)
        if (builder.srcRoot == null) {
            // If there is no srcRoot, then there should never be a srcTaskLeash
            assertNull(moveInfo.srcTaskLeash)
        } else {
            // Otherwise, we should have a srcTaskLeash iff we have a snapshot
            assertEquals(builder.crossDisplayTaskHasSnapshot, moveInfo.srcTaskLeash != null)
        }
    }

    @Test
    fun create_happyPath_returnsValidInfo() {
        val builder =
            TransitionInfoBuilder()
                .addRoot(isSrc = true)
                .addRoot(isSrc = false)
                .addCrossDisplayTask()
                .addLauncherChange()
        val info = builder.build()
        val moveInfo = CrossDisplayMoveTransitionInfo.create(info)
        assertValidMoveInfo(builder, moveInfo)
    }

    @Test
    fun create_noSrcRoot_returnsValidInfo() {
        val builder = TransitionInfoBuilder().addRoot(isSrc = false).addCrossDisplayTask()
        val info = builder.build()
        val moveInfo = CrossDisplayMoveTransitionInfo.create(info)
        assertValidMoveInfo(builder, moveInfo)
    }

    @Test
    fun create_noLauncherChange_returnsValidInfo() {
        val builder =
            TransitionInfoBuilder()
                .addRoot(isSrc = true)
                .addRoot(isSrc = false)
                .addCrossDisplayTask()
        val info = builder.build()
        val moveInfo = CrossDisplayMoveTransitionInfo.create(info)
        assertValidMoveInfo(builder, moveInfo)
    }

    @Test
    fun create_missingRequiredInfo_returnsNull() {
        val invalidBuilders =
            listOf(
                // Nothing
                TransitionInfoBuilder(),
                // No task moving between displays
                TransitionInfoBuilder()
                    .addRoot(isSrc = true)
                    .addRoot(isSrc = false)
                    .addLauncherChange(),
                // No destination root
                TransitionInfoBuilder().addRoot(isSrc = true).addCrossDisplayTask(),
            )

        invalidBuilders.forEach { builder ->
            val info = builder.build()
            assertNull(CrossDisplayMoveTransitionInfo.create(info))
        }
    }

    private fun verifyInitializedAsVisible(leash: SurfaceControl) {
        verify(mockTransaction, atLeastOnce()).setAlpha(leash, 1f)
        verify(mockTransaction, atLeastOnce()).setPosition(eq(leash), any(), any())
        verify(mockTransaction, atLeastOnce()).show(leash)
    }

    @Test
    fun setupInitialAnimationState_happyPath_reparentsLeashes() {
        val builder =
            TransitionInfoBuilder()
                .addRoot(isSrc = true)
                .addRoot(isSrc = false)
                .addCrossDisplayTask()
                .addLauncherChange()
        val toFrontChange = builder.addGenericTask(mode = WindowManager.TRANSIT_TO_FRONT)
        val toBackChange = builder.addGenericTask(mode = WindowManager.TRANSIT_TO_BACK)
        val info = builder.build()
        val moveInfo = CrossDisplayMoveTransitionInfo.create(info)!!

        CrossDisplayMoveTransition.setupInitialAnimationState(
            info,
            moveInfo,
            mockTransaction,
            /* dstCornerRadius= */ 0f,
        )

        // Parenting and visibility should follow the following logic:
        //  - The task moving between displays should have 2 leashes, both visible, and each leash
        //    should be parented to the corresponding animation root.
        //  - The launcher should be visible.
        //
        // If we're not in one of the above named cases, then we want to ensure:
        //  - Any TRANSIT_FRONT is visible.
        //  - Any TRANSIT_BACK is untouched (cross fade means we want to keep it as-is until the
        //    effect is played out)

        // Verify task state
        verify(mockTransaction).reparent(moveInfo.srcTaskLeash!!, moveInfo.srcRoot!!.leash)
        verify(mockTransaction).reparent(moveInfo.dstTaskLeash, moveInfo.dstRoot.leash)
        verifyInitializedAsVisible(moveInfo.dstTaskLeash)
        verifyInitializedAsVisible(moveInfo.srcTaskLeash!!)

        // Verify launcher state
        verifyInitializedAsVisible(moveInfo.launcherToFront!!.leash)

        // Verify default handling of TRANSIT_FRONT
        verifyInitializedAsVisible(toFrontChange.leash)

        // Verify default handling of TRANSIT_BACK
        verify(mockTransaction, never()).hide(toBackChange.leash)
        verify(mockTransaction, never()).show(toBackChange.leash)
        verify(mockTransaction, never()).setAlpha(eq(toBackChange.leash), any())
        verify(mockTransaction, never()).setPosition(eq(toBackChange.leash), any(), any())
    }

    @Test
    fun setupInitialAnimationState_noSrcRoot_srcTaskLeashIsNull() {
        val builder =
            TransitionInfoBuilder().addRoot(isSrc = false).addCrossDisplayTask(hasSnapshot = true)
        val info = builder.build()
        val moveInfo = CrossDisplayMoveTransitionInfo.create(info)!!

        CrossDisplayMoveTransition.setupInitialAnimationState(
            info,
            moveInfo,
            mockTransaction,
            /* dstCornerRadius= */ 0f,
        )

        // Verify reparenting
        verify(mockTransaction).reparent(moveInfo.dstTaskLeash, moveInfo.dstRoot.leash)

        // Null src leash means the src screenshot should have been set to null
        assertNull(moveInfo.srcTaskLeash)
    }

    @Test
    fun setupInitialAnimationState_closingActivityEmbedding_hidesActivity() {
        val activityEmbeddingLeash = mock<SurfaceControl>()
        val info =
            TransitionInfoBuilder()
                .addRoot(isSrc = false)
                .addCrossDisplayActivityEmbeddingTask(
                    activityEmbeddingLeash = activityEmbeddingLeash,
                    activityEmbeddingTransitMode = TRANSIT_CLOSE,
                )
                .build()
        val moveInfo = CrossDisplayMoveTransitionInfo.create(info)!!

        CrossDisplayMoveTransition.setupInitialAnimationState(
            info,
            moveInfo,
            mockTransaction,
            /* dstCornerRadius= */ 0f,
        )

        verify(mockTransaction).hide(activityEmbeddingLeash)
    }

    @Test
    fun setupInitialAnimationState_toBackActivityEmbedding_hidesActivity() {
        val activityEmbeddingLeash = mock<SurfaceControl>()
        val info =
            TransitionInfoBuilder()
                .addRoot(isSrc = false)
                .addCrossDisplayActivityEmbeddingTask(
                    activityEmbeddingLeash = activityEmbeddingLeash,
                    activityEmbeddingTransitMode = TRANSIT_TO_BACK,
                )
                .build()
        val moveInfo = CrossDisplayMoveTransitionInfo.create(info)!!

        CrossDisplayMoveTransition.setupInitialAnimationState(
            info,
            moveInfo,
            mockTransaction,
            /* dstCornerRadius= */ 0f,
        )

        verify(mockTransaction).hide(activityEmbeddingLeash)
    }

    @Test
    fun startAnimation_closingActivityEmbedding_nullContainer_doesNotCrash() {
        val info =
            TransitionInfoBuilder()
                .addRoot(isSrc = false)
                .addCrossDisplayActivityEmbeddingTask(taskContainer = null)
                .build()
        val moveInfo = CrossDisplayMoveTransitionInfo.create(info)!!

        CrossDisplayMoveTransition.setupInitialAnimationState(
            info,
            moveInfo,
            mockTransaction,
            /* dstCornerRadius= */ 0f,
        )

        // No crash is a pass
    }

    @Test
    fun setupInitialAnimationState_openingActivityEmbedding_usesRelOffset() {
        val builder = TransitionInfoBuilder().addRoot(isSrc = false).addCrossDisplayTask()
        val taskChange = builder.crossDisplayTask!!

        val openingLeash = mock<SurfaceControl>()
        builder.addOpeningActivityEmbeddingChange(
            parent = taskChange,
            leash = openingLeash,
            endRelOffsetX = 10,
            endRelOffsetY = 20,
            endAbsBounds = Rect(30, 40, 130, 140),
        )
        val info = builder.build()
        val moveInfo = CrossDisplayMoveTransitionInfo.create(info)!!

        CrossDisplayMoveTransition.setupInitialAnimationState(
            info,
            moveInfo,
            mockTransaction,
            /* dstCornerRadius= */ 0f,
        )

        // Verify that the child is reparented to its parent task leash
        verify(mockTransaction).reparent(openingLeash, moveInfo.dstTaskLeash)
        // Verify that the child's rel offset (10, 20) is used instead of abs bounds (30, 40)
        verify(mockTransaction).setPosition(openingLeash, 10f, 20f)
    }

    @Test
    fun getCornerRadiusForDisplay_withFreeformTask_returnsFreeformRadius() {
        val mockContext = mock<Context>()
        val mockResources = mock<android.content.res.Resources>()
        whenever(mockContext.resources).thenReturn(mockResources)
        val expectedRadius = 42f
        whenever(
                mockResources.getDimension(R.dimen.desktop_windowing_freeform_rounded_corner_radius)
            )
            .thenReturn(expectedRadius)

        val taskInfo = ActivityManager.RunningTaskInfo()
        taskInfo.configuration.windowConfiguration.windowingMode =
            WindowConfiguration.WINDOWING_MODE_FREEFORM

        val radius = CrossDisplayMoveTransition.getCornerRadiusForDisplay(mockContext, taskInfo)

        assertEquals(expectedRadius, radius)
    }

    @Test
    fun getCornerRadiusForDisplay_withFullscreenTask_fallsBackToDisplay() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val taskInfo = ActivityManager.RunningTaskInfo()
        taskInfo.configuration.windowConfiguration.windowingMode =
            WindowConfiguration.WINDOWING_MODE_FULLSCREEN

        val radius = CrossDisplayMoveTransition.getCornerRadiusForDisplay(context, taskInfo)

        assertEquals(QuickStepContract.getWindowCornerRadius(context), radius)
    }

    @Test
    fun setupInitialAnimationState_appliesCropAndCornerRadiusToDstTaskLeash() {
        val info = TransitionInfoBuilder().addRoot(isSrc = false).addCrossDisplayTask().build()
        val moveInfo = CrossDisplayMoveTransitionInfo.create(info)!!
        val testRadius = 15f

        CrossDisplayMoveTransition.setupInitialAnimationState(
            info,
            moveInfo,
            mockTransaction,
            /* dstCornerRadius= */ testRadius,
        )

        // Verify that the crop and corner radius are set on the destination task leash
        val expectedCrop = Rect(0, 0, moveInfo.dstBounds.width(), moveInfo.dstBounds.height())
        verify(mockTransaction).setCrop(eq(moveInfo.dstTaskLeash), eq(expectedCrop))
        verify(mockTransaction).setCornerRadius(eq(moveInfo.dstTaskLeash), eq(testRadius))
    }
}
