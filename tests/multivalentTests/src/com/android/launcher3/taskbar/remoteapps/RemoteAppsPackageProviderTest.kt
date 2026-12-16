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

package com.android.launcher3.taskbar.remoteapps

import android.app.ActivityManager
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import androidx.core.graphics.drawable.toDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.icons.LauncherIconProvider
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.SimpleBroadcastReceiver
import com.android.systemui.shared.system.ActivityManagerWrapper
import com.android.systemui.shared.system.TaskStackChangeListener
import com.android.systemui.shared.system.TaskStackChangeListeners
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class RemoteAppsPackageProviderTest {

    @get:Rule val context = SandboxApplication()

    private val mockActivityManagerWrapper = mock<ActivityManagerWrapper>()
    private val mockIconProvider = mock<LauncherIconProvider>()
    private val mockReceiver = mock<SimpleBroadcastReceiver>()
    private val mockTaskStackChangeListeners = mock<TaskStackChangeListeners>()

    private val mockSimpleBroadcastReceiverFactory =
        mock<SimpleBroadcastReceiver.Factory> {
            on { create(any(), any(), any()) } doReturn mockReceiver
        }

    private val mockPackageManager =
        mock<PackageManager> {
            on { queryIntentActivities(any<Intent>(), any<Int>()) } doReturn
                emptyList<ResolveInfo>()
        }

    private val testContext by lazy {
        object : ContextWrapper(context) {
            override fun getPackageManager() = mockPackageManager

            override fun getApplicationContext() = this
        }
    }

    @Test
    fun updateCacheAndNotify_noActivities_keepsPackageInfoNull() {
        val provider = createRemoteAppsPackageProvider()
        assertThat(provider.packageInfo.value).isNull()
    }

    @Test
    fun updateCacheAndNotify_withActivities_updatesPackageInfo_withFullBleedIcon() {
        val fullBleedIcon = TEST_ICON
        updateCacheAndNotify_withActivities_updatesPackageInfo(
            icon = fullBleedIcon,
            expectedIconMatcher = { actualIcon ->
                actualIcon == RemoteAppsPackageIcon(fullBleedIcon.constantState!!, false)
            },
        )
    }

    @Test
    fun updateCacheAndNotify_withActivities_updatesPackageInfo_withMonochromeIcon() {
        val adaptiveIcon = AdaptiveIconDrawable(null, null, TEST_ICON)
        updateCacheAndNotify_withActivities_updatesPackageInfo(
            icon = adaptiveIcon,
            expectedIconMatcher = { actualIcon ->
                val extraInsetFraction = AdaptiveIconDrawable.getExtraInsetFraction()
                val insets = extraInsetFraction / (1.0f + 2.0f * extraInsetFraction)
                val expectedIcon = InsetDrawable(adaptiveIcon.monochrome, insets)

                val actualDrawable = actualIcon?.constantState?.newDrawable() as? InsetDrawable
                val actualConstantState = actualDrawable?.drawable?.constantState
                val actualOpticalInsets = actualDrawable?.opticalInsets

                actualIcon?.isMonochrome == true &&
                    actualConstantState == expectedIcon.drawable?.constantState &&
                    actualOpticalInsets == expectedIcon.opticalInsets
            },
        )
    }

    @Test
    fun updateCacheAndNotify_withActivities_updatesPackageInfo_withNullTaskList() {
        updateCacheAndNotify_withActivities_updatesPackageInfo(
            taskList = null,
            expectedTaskListMatcher = { it?.isEmpty() == true },
        )
    }

    @Test
    fun updateCacheAndNotify_withActivities_updatesPackageInfo_withTask_matchingBaseActivity() {
        val task =
            mock<ActivityManager.RunningTaskInfo>().apply {
                val activityInfo = createResolveInfo().activityInfo
                val component = ComponentName(activityInfo.packageName, activityInfo.name)
                baseActivity = component
                displayId = 1
                taskId = 2
            }

        updateCacheAndNotify_withActivities_updatesPackageInfo(
            taskList = arrayOf(task),
            expectedTaskListMatcher = { actualTaskList ->
                actualTaskList == listOf(RemoteAppsPackageTask(task.taskId, task.displayId))
            },
        )
    }

    @Test
    fun updateCacheAndNotify_withActivities_updatesPackageInfo_withTask_matchingTopActivity() {
        val task =
            mock<ActivityManager.RunningTaskInfo>().apply {
                val activityInfo = createResolveInfo().activityInfo
                val component = ComponentName(activityInfo.packageName, activityInfo.name)
                displayId = 1
                taskId = 2
                topActivity = component
            }

        updateCacheAndNotify_withActivities_updatesPackageInfo(
            taskList = arrayOf(task),
            expectedTaskListMatcher = { actualTaskList ->
                actualTaskList == listOf(RemoteAppsPackageTask(task.taskId, task.displayId))
            },
        )
    }

    @Test
    fun updateCacheAndNotify_withActivities_updatesPackageInfo_withTask_noMatchingActivity() {
        val task = mock<ActivityManager.RunningTaskInfo>()
        updateCacheAndNotify_withActivities_updatesPackageInfo(
            taskList = arrayOf(task),
            expectedTaskListMatcher = { it?.isEmpty() == true },
        )
    }

    private fun updateCacheAndNotify_withActivities_updatesPackageInfo(
        icon: Drawable = TEST_ICON,
        expectedIconMatcher: (RemoteAppsPackageIcon?) -> Boolean = { true },
        taskList: Array<ActivityManager.RunningTaskInfo>? = null,
        expectedTaskListMatcher: (List<RemoteAppsPackageTask>?) -> Boolean = { true },
    ) {
        val resolveInfo = createResolveInfo()
        whenever(mockActivityManagerWrapper.getRunningTasks(false)).thenReturn(taskList)
        whenever(mockPackageManager.queryIntentActivities(any<Intent>(), any<Int>()))
            .thenReturn(listOf(resolveInfo))
        whenever(mockIconProvider.getIcon(any<ActivityInfo>())).thenReturn(icon)

        val localProvider = createRemoteAppsPackageProvider()
        UI_HELPER_EXECUTOR.submit {}.get()

        val packageInfo = localProvider.packageInfo.value
        assertThat(packageInfo?.icon.run(expectedIconMatcher)).isTrue()
        assertThat(packageInfo?.intent?.component?.packageName).isEqualTo(TEST_PACKAGE)
        assertThat(packageInfo?.taskList.run(expectedTaskListMatcher)).isTrue()
    }

    @Test
    fun updateTaskStackAndNotify_noPackageInfo_keepsPackageInfoNull() {
        val provider = createRemoteAppsPackageProvider()
        UI_HELPER_EXECUTOR.submit {}.get()
        assertThat(provider.packageInfo.value).isNull()

        val listener = argumentCaptor<TaskStackChangeListener>()
        verify(mockTaskStackChangeListeners).registerTaskStackListener(listener.capture())
        assertThat(listener.firstValue).isNotNull()

        listener.firstValue.onTaskStackChanged()
        UI_HELPER_EXECUTOR.submit {}.get()
        assertThat(provider.packageInfo.value).isNull()
    }

    @Test
    fun updateTaskStackAndNotify_withPackageInfo_updatesPackageInfo() {
        val icon = TEST_ICON
        val resolveInfo = createResolveInfo()
        var task: ActivityManager.RunningTaskInfo? = null

        whenever(mockActivityManagerWrapper.getRunningTasks(/* filterOnlyVisibleRecents= */ false))
            .thenAnswer { task?.let { arrayOf(it) } }
        whenever(mockPackageManager.queryIntentActivities(any<Intent>(), any<Int>()))
            .thenReturn(listOf(resolveInfo))
        whenever(mockIconProvider.getIcon(any<ActivityInfo>())).thenReturn(icon)

        val provider = createRemoteAppsPackageProvider()
        UI_HELPER_EXECUTOR.submit {}.get()
        val packageInfo = provider.packageInfo.value
        assertThat(packageInfo).isNotNull()
        assertThat(packageInfo!!.taskList).isEmpty()

        val listener = argumentCaptor<TaskStackChangeListener>()
        verify(mockTaskStackChangeListeners).registerTaskStackListener(listener.capture())
        assertThat(listener.firstValue).isNotNull()

        // Case: Null task.
        run {
            task = null
            listener.firstValue.onTaskStackChanged()
            UI_HELPER_EXECUTOR.submit {}.get()
            assertThat(provider.packageInfo.value)
                .isEqualTo(packageInfo.copy(taskList = emptyList()))
        }

        // Case: Task w/ no matching activity.
        run {
            task =
                mock<ActivityManager.RunningTaskInfo>().apply {
                    displayId = 1
                    taskId = 2
                }
            listener.firstValue.onTaskStackChanged()
            UI_HELPER_EXECUTOR.submit {}.get()
            assertThat(provider.packageInfo.value)
                .isEqualTo(packageInfo.copy(taskList = emptyList()))
        }

        // Case: Task w/ matching base activity.
        run {
            task =
                mock<ActivityManager.RunningTaskInfo>().apply {
                    baseActivity = packageInfo.intent.component
                    displayId = 3
                    taskId = 4
                }
            listener.firstValue.onTaskStackChanged()
            UI_HELPER_EXECUTOR.submit {}.get()
            val expectedTask = RemoteAppsPackageTask(task.taskId, task.displayId)
            assertThat(provider.packageInfo.value)
                .isEqualTo(packageInfo.copy(taskList = listOf(expectedTask)))
        }

        // Case: Task w/ matching top activity.
        run {
            task =
                mock<ActivityManager.RunningTaskInfo>().apply {
                    displayId = 5
                    taskId = 6
                    topActivity = packageInfo.intent.component
                }
            listener.firstValue.onTaskStackChanged()
            UI_HELPER_EXECUTOR.submit {}.get()
            val expectedTask = RemoteAppsPackageTask(task.taskId, task.displayId)
            assertThat(provider.packageInfo.value)
                .isEqualTo(packageInfo.copy(taskList = listOf(expectedTask)))
        }
    }

    private fun createRemoteAppsPackageProvider() =
        RemoteAppsPackageProvider(
            activityManagerWrapper = mockActivityManagerWrapper,
            context = testContext,
            backgroundExecutor = UI_HELPER_EXECUTOR,
            simpleBroadcastReceiverFactory = mockSimpleBroadcastReceiverFactory,
            daggerSingletonTracker = context.appComponent.daggerSingletonTracker,
            iconProvider = mockIconProvider,
            packageName = TEST_PACKAGE,
            taskStackChangeListeners = mockTaskStackChangeListeners,
        )

    private fun createResolveInfo() =
        ResolveInfo().apply {
            activityInfo =
                ActivityInfo().apply {
                    packageName = TEST_PACKAGE
                    name = TEST_ACTIVITY
                    applicationInfo = ApplicationInfo().apply { packageName = TEST_PACKAGE }
                }
        }

    private companion object {
        const val TEST_PACKAGE = "com.test.package"
        const val TEST_ACTIVITY = "TestActivity"
        val TEST_ICON = Color.RED.toDrawable()
    }
}
