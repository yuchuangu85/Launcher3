/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.launcher3.taskbar.allapps

import android.app.StatusBarManager
import android.content.ComponentName
import android.os.Process
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.annotations.RequiresFlagsDisabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Flags
import com.android.launcher3.Flags.FLAG_FIX_NOTIFICATION_SHADE_INTEGRATION
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherModel
import com.android.launcher3.appprediction.PredictionRowView
import com.android.launcher3.dagger.LauncherComponentProvider.appComponent
import com.android.launcher3.dot.DotInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.notification.NotificationKeyData
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.rules.SandboxParams
import com.android.launcher3.taskbar.rules.TaskbarAnimatorTestRule
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext_ModifiedComponent
import com.android.launcher3.util.ModelTestExtensions.preloadAppList
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.util.TestUtil
import com.android.launcher3.util.createAppInfo
import com.android.quickstep.TaskUtils
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
@MutatedComponent(target = TaskbarWindowSandboxContext_ModifiedComponent::class)
class TaskbarAllAppsControllerTest {

    @BindValue val taskUtils = mock<TaskUtils>()

    @get:Rule(order = 0) val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()
    @get:Rule(order = 1) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 2)
    val context =
        TaskbarWindowSandboxContext.create(
            params = SandboxParams(builderBase = mutatedComponentBuilder())
        )
    @get:Rule(order = 3) val taskbarUnitTestRule = TaskbarUnitTestRule(context)
    @get:Rule(order = 4) val animatorTestRule = TaskbarAnimatorTestRule(this)

    private val allAppsController by taskbarUnitTestRule.delegate { it.taskbarAllAppsController }
    private val overlayController by taskbarUnitTestRule.delegate { it.taskbarOverlayController }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_CLOSE_SYSTEM_WINDOWS_ON_SHOW_TASKBAR_ALL_APPS)
    fun testShow_closesSystemWindows() {
        runOnTaskbarUiThreadSync {
            allAppsController.show(/* animate= */ false, /* showKeyboard= */ false)
            verify(taskUtils).closeSystemWindowsAsync("allApps")
        }
    }

    @Test
    fun testToggle_once_showsAllApps() {
        runOnTaskbarUiThreadSync { allAppsController.toggle() }
        assertThat(allAppsController.isOpen).isTrue()
    }

    @Test
    fun testToggle_twice_closesAllApps() {
        runOnTaskbarUiThreadSync {
            allAppsController.toggle()
            allAppsController.toggle()
        }
        assertThat(allAppsController.isOpen).isFalse()
    }

    @Test
    @EnableFlags(FLAG_FIX_NOTIFICATION_SHADE_INTEGRATION)
    fun testToggle_flagEnabled_collapsesPanels() {
        val mockStatusBarManager = mock<StatusBarManager>()
        context.base.spyServiceForChildren(StatusBarManager::class.java) { mockStatusBarManager }

        runOnTaskbarUiThreadSync {
            taskbarUnitTestRule.activityContext.updateSysuiStateFlags(
                SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE,
                false,
            )
            allAppsController.toggle()
        }

        verify(mockStatusBarManager).collapsePanels()
    }

    @Test
    @DisableFlags(FLAG_FIX_NOTIFICATION_SHADE_INTEGRATION)
    fun testToggle_flagDisabled_doesNotCollapsePanels() {
        val mockStatusBarManager = mock<StatusBarManager>()
        context.base.spyServiceForChildren(StatusBarManager::class.java) { mockStatusBarManager }

        runOnTaskbarUiThreadSync {
            taskbarUnitTestRule.activityContext.updateSysuiStateFlags(
                SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE,
                false,
            )
            allAppsController.toggle()
        }

        verify(mockStatusBarManager, never()).collapsePanels()
    }

    @Test
    @EnableFlags(FLAG_FIX_NOTIFICATION_SHADE_INTEGRATION)
    fun testNotificationShadeExpanded_flagEnabled_closesAllApps() {
        runOnTaskbarUiThreadSync { allAppsController.toggle() }
        assertWithMessage("all apps controller after toggling on")
            .that(allAppsController.isOpen)
            .isTrue()

        runOnTaskbarUiThreadSync {
            taskbarUnitTestRule.activityContext.updateSysuiStateFlags(
                SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE,
                false,
            )
        }
        assertWithMessage("all apps controller after shade expands")
            .that(allAppsController.isOpen)
            .isFalse()
    }

    @Test
    @DisableFlags(FLAG_FIX_NOTIFICATION_SHADE_INTEGRATION)
    fun testNotificationShadeExpanded_flagDisabled_doesNotCloseAllApps() {
        runOnTaskbarUiThreadSync { allAppsController.toggle() }
        assertWithMessage("all apps controller after toggling on")
            .that(allAppsController.isOpen)
            .isTrue()

        runOnTaskbarUiThreadSync {
            taskbarUnitTestRule.activityContext.updateSysuiStateFlags(
                SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE,
                false,
            )
        }
        assertWithMessage("all apps controller after shade expands")
            .that(allAppsController.isOpen)
            .isTrue()
    }

    @Test
    fun testToggle_taskbarRecreated_allAppsReopened() {
        runOnTaskbarUiThreadSync { allAppsController.toggle() }
        taskbarUnitTestRule.recreateTaskbar()
        assertThat(allAppsController.isOpen).isTrue()
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_BIND_MODEL_USING_REPOSITORY)
    fun testSetApps_beforeOpened_cachesInfo() {
        val overlayContext =
            TestUtil.getOnTaskbarUiThread {
                allAppsController.setApps(TEST_APPS, 0, emptyMap())
                allAppsController.toggle()
                overlayController.requestWindow()
            }

        assertThat(overlayContext.appsView!!.appsStore.apps).isEqualTo(TEST_APPS)
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_BIND_MODEL_USING_REPOSITORY)
    fun testSetApps_afterOpened_updatesStore() {
        val overlayContext =
            TestUtil.getOnTaskbarUiThread {
                allAppsController.toggle()
                allAppsController.setApps(TEST_APPS, 0, emptyMap())
                overlayController.requestWindow()
            }

        assertThat(overlayContext.appsView!!.appsStore.apps).isEqualTo(TEST_APPS)
    }

    @Test
    fun testSetPredictedApps_beforeOpened_cachesInfo() {
        val predictedApps =
            TestUtil.getOnTaskbarUiThread {
                allAppsController.setPredictedApps(TEST_PREDICTED_APPS)
                allAppsController.toggle()

                overlayController
                    .requestWindow()
                    .appsView!!
                    .floatingHeaderView
                    .findFixedRowByType(PredictionRowView::class.java)
                    .predictedApps
            }

        assertThat(predictedApps).isEqualTo(TEST_PREDICTED_APPS)
    }

    @Test
    fun testSetPredictedApps_afterOpened_cachesInfo() {
        val predictedApps =
            TestUtil.getOnTaskbarUiThread {
                allAppsController.toggle()
                allAppsController.setPredictedApps(TEST_PREDICTED_APPS)

                overlayController
                    .requestWindow()
                    .appsView!!
                    .floatingHeaderView
                    .findFixedRowByType(PredictionRowView::class.java)
                    .predictedApps
            }

        assertThat(predictedApps).isEqualTo(TEST_PREDICTED_APPS)
    }

    @Test
    fun testUpdateNotificationDots_appInfo_hasDot() {
        if (LauncherModel.useModelRepositoryBinding()) {
            context.preloadAppList(TEST_APPS)
        }
        runOnTaskbarUiThreadSync {
            allAppsController.setApps(TEST_APPS, 0, emptyMap())
            allAppsController.toggle()
            val key = PackageUserKey.fromItemInfo(TEST_APPS[0])!!
            context.appComponent.notificationRepository.dispatchUpdate(
                mapOf(
                    key to
                        DotInfo.Builder()
                            .apply {
                                addOrUpdateNotificationKey(NotificationKeyData("key"))
                            }
                            .build()
                )
            ) {
                it == key
            }
        }

        // Ensure the recycler view fully inflates before trying to grab an icon.
        val btv =
            TestUtil.getOnTaskbarUiThread {
                overlayController
                    .requestWindow()
                    .appsView!!
                    .activeRecyclerView
                    .findViewHolderForAdapterPosition(0)
                    ?.itemView as? BubbleTextView
            }
        assertThat(btv?.hasDot()).isTrue()
    }

    @Test
    fun testUpdateNotificationDots_predictedApp_hasDot() {
        runOnTaskbarUiThreadSync {
            allAppsController.setPredictedApps(TEST_PREDICTED_APPS)
            allAppsController.toggle()
            val key = PackageUserKey.fromItemInfo(TEST_PREDICTED_APPS[0])!!
            context.appComponent.notificationRepository.dispatchUpdate(
                mapOf(
                    key to
                        DotInfo.Builder()
                            .apply {
                                addOrUpdateNotificationKey(NotificationKeyData("key"))
                            }
                            .build()
                )
            ) {
                it == key
            }
        }

        val btv =
            TestUtil.getOnTaskbarUiThread {
                overlayController
                    .requestWindow()
                    .appsView!!
                    .floatingHeaderView
                    .findFixedRowByType(PredictionRowView::class.java)
                    .getChildAt(0) as BubbleTextView
            }
        assertThat(btv.hasDot()).isTrue()
    }

    @Test
    fun testToggleSearch_searchEditTextFocused() {
        runOnTaskbarUiThreadSync { allAppsController.toggleSearch() }
        runOnTaskbarUiThreadSync {
            // All Apps is now attached to window. Open animation is posted but not started.
        }

        runOnTaskbarUiThreadSync {
            // Animation has started. Advance to end of animation.
            animatorTestRule.advanceTimeBy(overlayController.openDuration.toLong())
        }
        val hasFocus =
            TestUtil.getOnTaskbarUiThread {
                overlayController.requestWindow().appsView!!.searchUiManager.editText?.hasFocus()
            }
        assertThat(hasFocus).isTrue()
    }

    @Test
    fun testAllApps_nonDesktopDevice_hasDefaultHeight() {
        val isTablet = context.appComponent.idp.deviceType == InvariantDeviceProfile.TYPE_TABLET
        assumeTrue("Test only runs on tablet devices", isTablet)

        runOnTaskbarUiThreadSync { allAppsController.toggle() }

        val overlayContext = TestUtil.getOnTaskbarUiThread { overlayController.requestWindow() }
        val appsView = overlayContext.appsView
        assertThat(appsView).isNotNull()

        val slideInView = appsView!!.parent as TaskbarAllAppsSlideInView
        val lp = slideInView.layoutParams as com.android.launcher3.views.BaseDragLayer.LayoutParams

        assertThat(lp.height).isEqualTo(android.view.ViewGroup.LayoutParams.MATCH_PARENT)
    }

    companion object {
        val TEST_APPS =
            Array(16) {
                val cmp = ComponentName(
                    getInstrumentation().context,
                    "com.android.launcher3.tests.Activity$it",
                )
                createAppInfo(
                    cmp,
                    "Test App $it",
                    Process.myUserHandle()
                )
            }

        val TEST_PREDICTED_APPS = TEST_APPS.take(4).map { WorkspaceItemInfo(it) }
    }
}
