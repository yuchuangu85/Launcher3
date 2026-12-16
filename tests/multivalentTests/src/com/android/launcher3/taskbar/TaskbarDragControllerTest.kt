/*
 * Copyright (C) 2026 The Android Open Source Project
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

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.BubbleTextView
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.waitForIdleSync
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createHotseatWorkspaceItem
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createTask
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.quickstep.util.SingleTask
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class TaskbarDragControllerTest {

    @get:Rule(order = 0) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 1) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private val activityContext by taskbarUnitTestRule::activityContext
    private val dragController by taskbarUnitTestRule.delegate { it.taskbarDragController }

    private val userHandle = Process.myUserHandle()
    private val settingsComponent =
        ComponentName("com.android.settings", "com.android.settings.Settings")
    private val subActivityComponent =
        ComponentName(
            "com.android.settings",
            "com.android.settings.homepage.SettingsHomepageActivity",
        )

    @Test
    fun getComponentForSingleTask_resolvesLauncherComponentFromPackageManagerHelper() {
        val launcherApps = context.base.spyServiceForChildren(LauncherApps::class.java)
        val mockActivityInfo =
            mock<LauncherActivityInfo> { on { componentName } doReturn settingsComponent }
        doReturn(listOf(mockActivityInfo))
            .whenever(launcherApps)
            .getActivityList(eq("com.android.settings"), any<UserHandle>())

        val task =
            createTask(id = 1, componentName = subActivityComponent, localUserHandle = userHandle)
        val singleTask = SingleTask(task)

        val resolvedComponent = dragController.getComponentForSingleTask(singleTask, userHandle)
        assertThat(resolvedComponent).isEqualTo(settingsComponent)
    }

    @Test
    fun getComponentForSingleTask_whenNoLauncherActivity_returnsNull() {
        val launcherApps = context.base.spyServiceForChildren(LauncherApps::class.java)
        doReturn(emptyList<LauncherActivityInfo>())
            .whenever(launcherApps)
            .getActivityList(anyOrNull<String>(), any<UserHandle>())

        val task =
            createTask(id = 1, componentName = subActivityComponent, localUserHandle = userHandle)
        val singleTask = SingleTask(task)

        val resolvedComponent = dragController.getComponentForSingleTask(singleTask, userHandle)
        assertThat(resolvedComponent).isNull()
    }

    @Test
    fun getMainActivityLaunchIntent_whenSecurityExceptionThrown_returnsNullWithoutCrashing() {
        val launcherApps = context.base.spyServiceForChildren(LauncherApps::class.java)
        doThrow(
                SecurityException(
                    "Attempt to launch activity without category Intent.CATEGORY_LAUNCHER"
                )
            )
            .whenever(launcherApps)
            .getMainActivityLaunchIntent(
                any<ComponentName>(),
                anyOrNull<Bundle>(),
                any<UserHandle>(),
            )

        val result = dragController.getMainActivityLaunchIntent(subActivityComponent, userHandle)
        assertThat(result).isNull()
    }

    @Test
    fun getMainActivityLaunchIntent_whenSuccessful_returnsPendingIntent() {
        val pendingIntent =
            PendingIntent.getActivity(
                context,
                0,
                Intent().setComponent(settingsComponent),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val launcherApps = context.base.spyServiceForChildren(LauncherApps::class.java)
        doReturn(pendingIntent)
            .whenever(launcherApps)
            .getMainActivityLaunchIntent(
                any<ComponentName>(),
                anyOrNull<Bundle>(),
                any<UserHandle>(),
            )

        val result = dragController.getMainActivityLaunchIntent(settingsComponent, userHandle)
        assertThat(result).isSameInstanceAs(pendingIntent)
    }

    @Test
    fun getMainActivityLaunchIntent_whenComponentNull_returnsNull() {
        val result = dragController.getMainActivityLaunchIntent(null, userHandle)
        assertThat(result).isNull()
    }

    private fun createIconView(): BubbleTextView {
        val itemInfo = createHotseatWorkspaceItem()
        return BubbleTextView(activityContext).apply { tag = itemInfo }
    }

    @Test
    fun startDrag_cancelledBeforeInternalDrag_abortsAndDoesNotStartInternalDrag() {
        val iconView = createIconView()
        runOnTaskbarUiThreadSync {
            dragController.startDragWithMouse(iconView)
            assertThat(dragController.isDragging).isTrue()

            val cancelled = dragController.cancelPendingDrag()
            assertThat(cancelled).isTrue()
            assertThat(dragController.isDragging).isFalse()
        }

        activityContext.uiExecutor.waitForIdleSync()

        assertThat(dragController.isDragging).isFalse()
    }

    @Test
    fun cancelPendingDrag_whenNoPendingDrag_returnsFalse() {
        runOnTaskbarUiThreadSync { assertThat(dragController.cancelPendingDrag()).isFalse() }
    }

    @Test
    fun cancelPendingDrag_calledMultipleTimes_onlyCancelsOnce() {
        val iconView = createIconView()
        runOnTaskbarUiThreadSync {
            dragController.startDragWithMouse(iconView)
            assertThat(dragController.cancelPendingDrag()).isTrue()
            assertThat(dragController.cancelPendingDrag()).isFalse()
        }
    }

    @Test
    fun onDragLayerDispatchTouchEvent_actionCancel_abortsPendingDrag() {
        val iconView = createIconView()
        runOnTaskbarUiThreadSync {
            dragController.startDragWithMouse(iconView)
            assertThat(dragController.isDragging).isTrue()

            val cancelEvent = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
            dragController.onDragLayerDispatchTouchEvent(cancelEvent)
            cancelEvent.recycle()

            assertThat(dragController.isDragging).isFalse()
            assertThat(dragController.cancelPendingDrag()).isFalse()
        }
    }

    @Test
    fun onDragLayerDispatchTouchEvent_actionUp_abortsPendingDrag() {
        val iconView = createIconView()
        runOnTaskbarUiThreadSync {
            dragController.startDragWithMouse(iconView)
            assertThat(dragController.isDragging).isTrue()

            val upEvent = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_UP, 0f, 0f, 0)
            dragController.onDragLayerDispatchTouchEvent(upEvent)
            upEvent.recycle()

            assertThat(dragController.isDragging).isFalse()
            assertThat(dragController.cancelPendingDrag()).isFalse()
        }
    }

    @Test
    fun onDragLayerDispatchTouchEvent_actionMove_doesNotAbortPendingDrag() {
        val iconView = createIconView()
        runOnTaskbarUiThreadSync {
            dragController.startDragWithMouse(iconView)
            assertThat(dragController.isDragging).isTrue()

            val moveEvent = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_MOVE, 0f, 0f, 0)
            dragController.onDragLayerDispatchTouchEvent(moveEvent)
            moveEvent.recycle()

            assertThat(dragController.isDragging).isTrue()
            assertThat(dragController.cancelPendingDrag()).isTrue()
        }
    }

    @Test
    fun cancelDrag_whenDragPendingStart_interceptsAndBypassesSuperCancelDrag() {
        val iconView = createIconView()
        runOnTaskbarUiThreadSync {
            dragController.startDragWithMouse(iconView)
            assertThat(dragController.isDragging).isTrue()

            dragController.cancelDrag()

            assertThat(dragController.isDragging).isFalse()
            assertThat(dragController.cancelPendingDrag()).isFalse()
        }

        activityContext.uiExecutor.waitForIdleSync()
        assertThat(dragController.isDragging).isFalse()
    }

    @Test
    fun onDestroy_cancelsPendingDrag() {
        val iconView = createIconView()
        runOnTaskbarUiThreadSync {
            dragController.startDragWithMouse(iconView)
            assertThat(dragController.isDragging).isTrue()

            dragController.onDestroy()

            assertThat(dragController.isDragging).isFalse()
            assertThat(dragController.cancelPendingDrag()).isFalse()
        }
    }
}
