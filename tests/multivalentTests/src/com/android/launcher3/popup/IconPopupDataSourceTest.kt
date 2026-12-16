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

package com.android.launcher3.popup

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.UserManager
import android.os.UserManager.DISALLOW_APPS_CONTROL
import android.os.UserManager.DISALLOW_UNINSTALL_APPS
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.security.Flags.FLAG_APP_LOCK_APIS
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags.FLAG_ENABLE_APP_LOCK_SHORTCUT
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_ALL_APPS
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT_PREDICTION
import com.android.launcher3.model.IModelWriter
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.AppsListData
import com.android.launcher3.model.data.AppsListData.Companion.FLAG_PRIVATE_PROFILE_QUIET_MODE_ENABLED
import com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_APP_LOCK_SUPPORTED
import com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_NOT_PINNABLE
import com.android.launcher3.model.data.PackageItemInfo
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.util.Executors
import com.android.launcher3.util.LauncherBindableItemsContainer
import com.android.launcher3.util.LauncherModelHelper.ACTIVITY_LIST
import com.android.launcher3.util.LauncherModelHelper.TEST_PACKAGE
import com.android.launcher3.util.RunnableList
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestActivityContext
import com.android.launcher3.util.TestUtil
import com.android.launcher3.util.rule.MockUsersRule
import com.android.launcher3.util.rule.MockUsersRule.MockUser
import com.android.launcher3.views.PredictedAppIcon
import com.android.launcher3.widget.model.WidgetsListContentEntry
import com.android.users.UserType
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class IconPopupDataSourceTest {

    @get:Rule val flags = SetFlagsRule()
    @get:Rule val mockito = MockitoJUnit.rule()
    @get:Rule val app = SandboxApplication()
    @get:Rule val mockUsersRule = MockUsersRule(app)
    @get:Rule val activity = TestActivityContext(app)

    val homeRepo: HomeScreenRepository
        get() = app.appComponent.testableModelState.homeRepo

    val dataSource: IconPopupDataSource
        get() =
            (activity.activityComponent.popupController as PopupControllerImpl)
                .iconMappers
                .filterIsInstance<IconPopupDataSource>()
                .first()

    @Test
    fun test_widgets_shown() {
        activity.myContent = DesktopContent
        val item = createTestInfo()
        homeRepo.dispatchWidgetsChange(
            listOf(
                WidgetsListContentEntry(
                    PackageItemInfo(item.targetPackage, item.user),
                    "test",
                    listOf(mock()),
                )
            )
        )

        assertThat(dataSource.getWidgetsTarget(item)).isNotNull()
    }

    @Test
    fun test_widgets_not_shown_for_non_desktop() {
        val item = createTestInfo()
        homeRepo.dispatchWidgetsChange(
            listOf(
                WidgetsListContentEntry(
                    PackageItemInfo(item.targetPackage, item.user),
                    "test",
                    listOf(mock()),
                )
            )
        )
        assertThat(dataSource.getWidgetsTarget(item)).isNull()
    }

    @Test
    fun test_widgets_not_shown_when_no_widget() {
        activity.myContent = DesktopContent
        val item = createTestInfo()
        assertThat(dataSource.getWidgetsTarget(item)).isNull()
    }

    @Test
    fun test_do_not_suggest_shown() {
        assertThat(
                dataSource.getDoNotSuggestTarget(
                    createTestInfo().apply { container = CONTAINER_HOTSEAT_PREDICTION }
                )
            )
            .isNotNull()
    }

    @Test
    fun test_do_not_suggest_not_shown_for_container() {
        assertThat(dataSource.getDoNotSuggestTarget(createTestInfo())).isNull()
    }

    @Test
    fun test_uninstall_target_shown() {
        assertThat(dataSource.getUnInstallTarget(createTestInfo())).isNotNull()
    }

    @Test
    fun test_uninstall_target_not_shown_for_container() {
        assertThat(
                dataSource.getUnInstallTarget(
                    createTestInfo().apply { container = CONTAINER_HOTSEAT_PREDICTION }
                )
            )
            .isNull()
    }

    @Test
    fun test_uninstall_target_not_shown_with_disallow_apps_control() {
        val userManager = app.spyService(UserManager::class.java)
        val restrictions = Bundle().apply { putBoolean(DISALLOW_APPS_CONTROL, true) }
        doReturn(restrictions).whenever(userManager).getUserRestrictions(any())
        assertThat(dataSource.getUnInstallTarget(createTestInfo())).isNull()
    }

    @Test
    fun test_uninstall_target_not_shown_with_disallow_uninstall_apps() {
        val userManager = app.spyService(UserManager::class.java)
        val restrictions = Bundle().apply { putBoolean(DISALLOW_UNINSTALL_APPS, true) }
        doReturn(restrictions).whenever(userManager).getUserRestrictions(any())
        assertThat(dataSource.getUnInstallTarget(createTestInfo())).isNull()
    }

    @EnableFlags(FLAG_ENABLE_APP_LOCK_SHORTCUT, FLAG_APP_LOCK_APIS)
    @Test
    fun test_app_lock_shown() {
        val item =
            createTestInfo().apply {
                runtimeStatusFlags = runtimeStatusFlags.or(FLAG_APP_LOCK_SUPPORTED)
            }
        assertThat(dataSource.getAppLockTarget(item)).isNotNull()
    }

    @EnableFlags(FLAG_ENABLE_APP_LOCK_SHORTCUT, FLAG_APP_LOCK_APIS)
    @Test
    fun test_app_lock_not_shown() {
        val item =
            createTestInfo().apply {
                runtimeStatusFlags = runtimeStatusFlags.and(FLAG_APP_LOCK_SUPPORTED.inv())
            }
        assertThat(dataSource.getAppLockTarget(item)).isNull()
    }

    @EnableFlags(FLAG_ENABLE_APP_LOCK_SHORTCUT, FLAG_APP_LOCK_APIS)
    @Test
    fun test_app_lock_launched() {
        val item =
            createTestInfo().apply {
                runtimeStatusFlags = runtimeStatusFlags.or(FLAG_APP_LOCK_SUPPORTED)
            }

        val pendingIntent: PendingIntent = mock()
        doReturn(pendingIntent)
            .whenever(app.packageManager)
            .getEnableAppLockIntentForPackage(any(), any())
        val spyContext = spy(activity)
        doReturn(RunnableList())
            .whenever(spyContext)
            .sendPendingIntentWithAnimation(any(), any(), any())

        val popupData = dataSource.getAppLockTarget(item)
        assertThat(popupData).isNotNull()
        popupData!!.popupAction.invoke(spyContext, item, mock())

        TestUtil.runOnExecutorSync(Executors.ORDERED_BG_EXECUTOR) {}
        TestUtil.runOnExecutorSync(activity.uiExecutor) {}
        verify(spyContext).sendPendingIntentWithAnimation(any(), eq(pendingIntent), any())
    }

    @MockUser(UserType.MAIN)
    @MockUser(UserType.PRIVATE)
    @Test
    fun test_private_install_shown() {
        assertThat(dataSource.getPrivateInstallTarget(createTestInfo())).isNotNull()
    }

    @MockUser(UserType.MAIN)
    @MockUser(UserType.PRIVATE)
    @Test
    fun test_private_install_not_shown_quiet_mode() {
        app.appComponent.testableModelState.appsRepo.dispatchChange(
            AppsListData(arrayOf(), FLAG_PRIVATE_PROFILE_QUIET_MODE_ENABLED)
        )
        assertThat(dataSource.getPrivateInstallTarget(createTestInfo())).isNull()
    }

    @MockUser(UserType.MAIN)
    @Test
    fun test_private_install_not_shown_no_private_user() {
        assertThat(dataSource.getPrivateInstallTarget(createTestInfo())).isNull()
    }

    @MockUser(UserType.MAIN)
    @MockUser(UserType.PRIVATE)
    @Test
    fun test_private_install_shown_app_not_installed() {
        app.appComponent.testableModelState.appsRepo.dispatchChange(
            AppsListData(arrayOf(createTestInfo()), 0)
        )
        assertThat(dataSource.getPrivateInstallTarget(createTestInfo())).isNotNull()
    }

    @MockUser(UserType.MAIN)
    @MockUser(UserType.PRIVATE)
    @Test
    fun test_private_install_not_shown_app_installed() {
        app.appComponent.testableModelState.appsRepo.dispatchChange(
            AppsListData(
                arrayOf(createTestInfo().apply { user = mockUsersRule.findUser { it.isPrivate } }),
                0,
            )
        )
        assertThat(dataSource.getPrivateInstallTarget(createTestInfo())).isNull()
    }

    @Test
    fun test_pin_prediction_shown() {
        val popup =
            dataSource.getHotseatPredictionData(
                createTestInfo().apply { container = CONTAINER_HOTSEAT_PREDICTION }
            )
        assertThat(popup).isNotNull()

        val mockWriter = mock<IModelWriter>()
        val spyContext = spy(activity)
        doReturn(mockWriter).whenever(spyContext).modelWriter
        val targetView = mock<PredictedAppIcon>()

        TestUtil.runOnExecutorSync(activity.uiExecutor) {
            popup!!
                .popupAction
                .invoke(spyContext, createTestInfo().makeWorkspaceItem(app), targetView)
        }
        verify(mockWriter).addItemToDatabase(any(), eq(CONTAINER_HOTSEAT), any(), any(), any())
        verify(targetView).pin(any())
    }

    @Test
    fun test_pin_prediction_not_shown_wrong_container() {
        assertThat(dataSource.getHotseatPredictionData(createTestInfo())).isNull()
    }

    @MockUser(UserType.MAIN)
    @MockUser(UserType.PRIVATE)
    @Test
    fun test_pin_prediction_not_shown_private_user() {
        assertThat(
                dataSource.getHotseatPredictionData(
                    createTestInfo().apply { user = mockUsersRule.findUser { it.isPrivate } }
                )
            )
            .isNull()
    }

    @Test
    fun test_add_to_workspace_shown() {
        activity.myContent = DesktopContent
        assertThat(dataSource.getWorkspacePinningData(createTestInfo())).isNotNull()
    }

    @Test
    fun test_add_to_workspace_not_shown_content_not_supported() {
        assertThat(dataSource.getWorkspacePinningData(createTestInfo())).isNull()
    }

    @Test
    fun test_add_to_workspace_not_shown_item_not_pinnable() {
        activity.myContent = DesktopContent
        assertThat(
                dataSource.getWorkspacePinningData(
                    createTestInfo().apply {
                        runtimeStatusFlags = runtimeStatusFlags.or(FLAG_NOT_PINNABLE)
                    }
                )
            )
            .isNull()
    }

    private fun createTestInfo() =
        AppInfo().apply {
            componentName = ComponentName(TEST_PACKAGE, ACTIVITY_LIST[0])
            intent = Intent().setComponent(componentName)
            container = CONTAINER_ALL_APPS
        }

    private object DesktopContent : LauncherBindableItemsContainer {

        override fun mapOverItems(op: LauncherBindableItemsContainer.ItemOperator) = null

        override fun isContainerSupported(container: Int) = true
    }
}
