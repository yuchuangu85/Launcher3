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

package com.android.quickstep

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.UserHandle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags
import com.android.launcher3.concurrent.annotations.Ui
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.display.DisplayController
import com.android.launcher3.icons.BaseIconFactory
import com.android.launcher3.icons.BaseIconFactory.IconOptions
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.icons.FastBitmapDrawable
import com.android.launcher3.icons.IconCache
import com.android.launcher3.icons.cache.IconLoadRequest
import com.android.launcher3.pm.UserCache
import com.android.launcher3.util.DaggerSingletonTracker
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.PostUnlockObject
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.StaticMockRule
import com.android.launcher3.util.StaticMockRule.Companion.staticMockHelper
import com.android.launcher3.util.TaskKeyUtil.createTaskKey
import com.android.launcher3.util.UserIconInfo
import com.android.launcher3.util.coroutines.DispatcherProvider
import com.android.systemui.shared.recents.model.Task
import com.android.systemui.shared.system.PackageManagerWrapper
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.Executor
import javax.inject.Named
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.anyInt
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.stub
import org.mockito.kotlin.times
import org.mockito.kotlin.verify

@OptIn(ExperimentalCoroutinesApi::class)
@SmallTest
@RunWith(LauncherMultivalentJUnit::class)
@MutatedComponent(target = LauncherAppComponent::class)
class TaskIconCacheTest {

    private val packageManagerWrapperStatic = staticMockHelper<PackageManagerWrapper>()
    private val taskDescriptionStatic = staticMockHelper<ActivityManager.TaskDescription>()

    @get:Rule(order = 0)
    val mockito = StaticMockRule(packageManagerWrapperStatic, taskDescriptionStatic)
    @get:Rule(order = 1) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 2) val app = SandboxApplication().withModelDependency()

    @BindValue @Mock lateinit var displayController: DisplayController
    @BindValue @Mock lateinit var dispatcherProvider: DispatcherProvider
    @BindValue
    @Mock
    lateinit var themeManagerWrapper: PostUnlockObject<com.android.launcher3.graphics.ThemeManager>
    @BindValue @Mock lateinit var launcherIconCache: PostUnlockObject<IconCache>
    @Ui @BindValue @Mock lateinit var uiExecutor: Executor
    @BindValue @Mock lateinit var daggerSingletonTracker: DaggerSingletonTracker

    @Mock private lateinit var mockIconCache: IconCache
    @BindValue @Mock lateinit var mockUserCache: UserCache
    @Mock private lateinit var mockIconFactory: BaseIconFactory
    private val mockBitmapInfo = BitmapInfo.LOW_RES_INFO
    @Mock private lateinit var mockIconLoadRequest: IconLoadRequest<ApplicationInfo>
    @Mock private lateinit var mockDrawable: Drawable

    @BindValue
    @Named("taskDescriptionAllowlist")
    val taskDescriptionAllowlist: Set<String> = setOf(TEST_PACKAGE)

    private lateinit var sut: TaskIconCache

    @Before
    fun setUp() {
        val testDispatcher = UnconfinedTestDispatcher()
        dispatcherProvider.stub { on { ioBackground } doReturn testDispatcher }
        launcherIconCache.stub { on { getIfReady() } doReturn mockIconCache }
        mockIconCache.stub {
            on { iconFactory } doReturn mockIconFactory
            on { getIconLoadRequest<ApplicationInfo>(any(), any(), any()) } doReturn
                mockIconLoadRequest
        }
        mockIconLoadRequest.stub {
            on { getIcon(any<ApplicationInfo>()) } doReturn mockDrawable
            on { getIcon(any<ComponentInfo>()) } doReturn mockDrawable
        }

        val mockUserIconInfo = mock<UserIconInfo>()
        mockUserCache.stub { on { getUserInfo(any()) } doReturn mockUserIconInfo }

        val activityInfo =
            ActivityInfo().apply {
                applicationInfo =
                    ApplicationInfo().apply {
                        packageName = TEST_PACKAGE
                        nonLocalizedLabel = DEFAULT_LABEL
                    }
                nonLocalizedLabel = DEFAULT_LABEL
            }

        val mockPackageManagerWrapper =
            mock<PackageManagerWrapper>().stub {
                on { getActivityInfo(any(), any()) } doReturn activityInfo
            }
        packageManagerWrapperStatic
            .whenever { PackageManagerWrapper.getInstance() }
            .thenReturn(mockPackageManagerWrapper)

        app.initDaggerComponent(mutatedComponentBuilder())
        sut = app.appComponent.taskIconCache
    }

    private fun createTask(
        taskDescription: ActivityManager.TaskDescription? = null,
        packageName: String = TEST_PACKAGE,
    ): Task {
        val component = ComponentName(packageName, "Activity")
        val taskKey =
            createTaskKey(
                userId = UserHandle.myUserId(),
                taskId = 1,
                intent = Intent().setComponent(component),
                sourceComponent = component,
                taskDescriptionIcon = taskDescription?.rawIcon,
                taskDescriptionLabel = taskDescription?.label,
            )
        return Task(taskKey).apply { this.taskDescription = taskDescription }
    }

    private fun createTaskDescription(
        rawIcon: Icon? = null,
        badge: Icon? = null,
        label: String? = null,
        primaryColor: Int = PRIMARY_COLOR,
    ) =
        ActivityManager.TaskDescription.Builder()
            .setIcon(rawIcon)
            .setBadge(badge)
            .setLabel(label)
            .setPrimaryColor(primaryColor)
            .build()

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagEnabled_usesRawIconIfAvailable() = runTest {
        val mockRawIcon = mock<Icon>()
        val expectedDrawable = mock<Drawable>()
        mockRawIcon.stub { on { loadDrawable(any()) } doReturn expectedDrawable }

        mockIconFactory.stub {
            on { createBadgedIconBitmap(eq(expectedDrawable), any()) } doReturn mockBitmapInfo
        }

        sut.getIcon(createTask(createTaskDescription(rawIcon = mockRawIcon)))

        val optionsCaptor = argumentCaptor<IconOptions>()
        verify(mockIconFactory)
            .createBadgedIconBitmap(eq(expectedDrawable), optionsCaptor.capture())
        verify(mockIconLoadRequest, never()).getIcon(any<ActivityInfo>())
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagEnabled_loadsIconFromTaskDescriptionIfRawIconUnavailable() = runTest {
        val mockBitmap = mock<Bitmap>()
        val drawableCaptor = argumentCaptor<Drawable>()
        mockIconFactory.stub {
            on { createBadgedIconBitmap(drawableCaptor.capture(), any()) } doReturn mockBitmapInfo
        }

        taskDescriptionStatic
            .whenever {
                ActivityManager.TaskDescription.loadTaskDescriptionIcon(
                    eq(TEST_ICON_FILENAME),
                    anyInt(),
                )
            }
            .thenReturn(mockBitmap)

        sut.getIcon(
            createTask(
                mock<ActivityManager.TaskDescription>().stub {
                    on { getRawIcon() } doReturn null
                    on { iconFilename } doReturn TEST_ICON_FILENAME
                    on { primaryColor } doReturn PRIMARY_COLOR
                }
            )
        )

        val capturedDrawable = drawableCaptor.firstValue as BitmapDrawable
        assertThat(capturedDrawable.bitmap).isEqualTo(mockBitmap)
        verify(mockIconLoadRequest, never()).getIcon(any<ActivityInfo>())
        val optionsCaptor = argumentCaptor<IconOptions>()
        verify(mockIconFactory).createBadgedIconBitmap(any(), optionsCaptor.capture())
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_usesPackageIconIfNoTaskDescription() = runTest {
        mockIconFactory.stub {
            on { createBadgedIconBitmap(eq(mockDrawable), any()) } doReturn mockBitmapInfo
        }

        sut.getIcon(createTask(null))

        verify(mockIconLoadRequest).getIcon(any<ComponentInfo>())
        verify(mockIconFactory).createBadgedIconBitmap(eq(mockDrawable), any())
    }

    @Test
    @DisableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagDisabled_usesInMemoryIconIfAvailable() = runTest {
        val mockInMemoryBitmap = mock<Bitmap>()
        val drawableCaptor = argumentCaptor<Drawable>()
        mockIconFactory.stub {
            on { createBadgedIconBitmap(drawableCaptor.capture(), any()) } doReturn mockBitmapInfo
        }

        sut.getIcon(
            createTask(
                mock<ActivityManager.TaskDescription>().stub {
                    on { inMemoryIcon } doReturn mockInMemoryBitmap
                    on { primaryColor } doReturn PRIMARY_COLOR
                }
            )
        )

        val capturedDrawable = drawableCaptor.firstValue as BitmapDrawable
        assertThat(capturedDrawable.bitmap).isEqualTo(mockInMemoryBitmap)
        verify(mockIconLoadRequest, never()).getIcon(any<ActivityInfo>())
        val optionsCaptor = argumentCaptor<IconOptions>()
        verify(mockIconFactory).createBadgedIconBitmap(any(), optionsCaptor.capture())
    }

    @Test
    @DisableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagDisabled_loadsIconFromTaskDescriptionIfRawIconUnavailable() = runTest {
        val mockBitmap = mock<Bitmap>()
        val drawableCaptor = argumentCaptor<Drawable>()
        mockIconFactory.stub {
            on { createBadgedIconBitmap(drawableCaptor.capture(), any()) } doReturn mockBitmapInfo
        }

        taskDescriptionStatic
            .whenever {
                ActivityManager.TaskDescription.loadTaskDescriptionIcon(
                    eq(TEST_ICON_FILENAME),
                    anyInt(),
                )
            }
            .thenReturn(mockBitmap)

        sut.getIcon(
            createTask(
                mock<ActivityManager.TaskDescription>().stub {
                    on { inMemoryIcon } doReturn null
                    on { iconFilename } doReturn TEST_ICON_FILENAME
                    on { primaryColor } doReturn PRIMARY_COLOR
                }
            )
        )

        val capturedDrawable = drawableCaptor.firstValue as BitmapDrawable
        assertThat(capturedDrawable.bitmap).isEqualTo(mockBitmap)
        verify(mockIconLoadRequest, never()).getIcon(any<ActivityInfo>())
        val optionsCaptor = argumentCaptor<IconOptions>()
        verify(mockIconFactory).createBadgedIconBitmap(any(), optionsCaptor.capture())
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagEnabled_taskDescriptionIconChangeInvalidatesCache() = runTest {
        val mockRawIcon1 = mock<Icon>()
        val mockRawIcon2 = mock<Icon>()
        val drawable1 = mock<FastBitmapDrawable>()
        val drawable2 = mock<FastBitmapDrawable>()
        mockRawIcon1.stub { on { loadDrawable(any()) } doReturn drawable1 }
        mockRawIcon2.stub { on { loadDrawable(any()) } doReturn drawable2 }

        val bitmapInfo1 =
            mock<BitmapInfo>().stub { on { newIcon(any(), any(), anyOrNull()) } doReturn drawable1 }
        val bitmapInfo2 =
            mock<BitmapInfo>().stub { on { newIcon(any(), any(), anyOrNull()) } doReturn drawable2 }
        mockIconFactory.stub {
            on { createBadgedIconBitmap(eq(drawable1), any()) } doReturn bitmapInfo1
            on { createBadgedIconBitmap(eq(drawable2), any()) } doReturn bitmapInfo2
        }

        val taskDesc1 = createTaskDescription(rawIcon = mockRawIcon1)
        val taskDesc2 = createTaskDescription(rawIcon = mockRawIcon2)

        val task1 = createTask(taskDesc1)
        val entry1 = sut.getIcon(task1)
        assertThat(entry1.icon).isEqualTo(drawable1)

        val task1Again = createTask(taskDesc1)
        val entry1Cached = sut.getIcon(task1Again)
        assertThat(entry1Cached.icon).isEqualTo(drawable1)
        verify(mockIconFactory, times(1)).createBadgedIconBitmap(eq(drawable1), any())

        val task2 = createTask(taskDesc2)
        val entry2 = sut.getIcon(task2)
        assertThat(entry2.icon).isEqualTo(drawable2)
        verify(mockIconFactory, times(1)).createBadgedIconBitmap(eq(drawable2), any())
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagEnabled_taskDescriptionLabelChangeInvalidatesCache() = runTest {
        val mockRawIcon = mock<Icon>()
        val drawable = mock<FastBitmapDrawable>()
        mockRawIcon.stub { on { loadDrawable(any()) } doReturn drawable }

        val bitmapInfo =
            mock<BitmapInfo>().stub { on { newIcon(any(), any(), anyOrNull()) } doReturn drawable }
        mockIconFactory.stub {
            on { createBadgedIconBitmap(eq(drawable), any()) } doReturn bitmapInfo
        }

        val taskDesc1 = createTaskDescription(rawIcon = mockRawIcon, label = "Label 1")
        val taskDesc2 = createTaskDescription(rawIcon = mockRawIcon, label = "Label 2")

        val task1 = createTask(taskDesc1)
        sut.getIcon(task1)
        verify(mockIconFactory, times(1)).createBadgedIconBitmap(eq(drawable), any())

        val task1Again = createTask(taskDesc1)
        sut.getIcon(task1Again)
        verify(mockIconFactory, times(1)).createBadgedIconBitmap(eq(drawable), any())

        val task2 = createTask(taskDesc2)
        sut.getIcon(task2)
        verify(mockIconFactory, times(2)).createBadgedIconBitmap(eq(drawable), any())
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagEnabled_usesTaskDescriptionLabelIfAvailable() = runTest {
        mockIconFactory.stub { on { createBadgedIconBitmap(any(), any()) } doReturn mockBitmapInfo }

        val taskDesc = createTaskDescription(label = CUSTOM_LABEL)

        val entry = sut.getIcon(createTask(taskDescription = taskDesc))
        assertThat(entry.title).isEqualTo(CUSTOM_LABEL)
    }

    @Test
    @DisableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagDisabled_usesActivityInfoLabel() = runTest {
        mockIconFactory.stub { on { createBadgedIconBitmap(any(), any()) } doReturn mockBitmapInfo }

        val taskDesc = createTaskDescription(label = CUSTOM_LABEL)

        val entry = sut.getIcon(createTask(taskDescription = taskDesc))
        assertThat(entry.title).isEqualTo(DEFAULT_LABEL)
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagEnabled_notAllowlisted_fallsBackToStandardIconAndLabel() = runTest {
        val mockRawIcon = mock<Icon>()
        val rawDrawable = mock<Drawable>()
        mockRawIcon.stub { on { loadDrawable(any()) } doReturn rawDrawable }

        mockIconFactory.stub {
            on { createBadgedIconBitmap(eq(mockDrawable), any()) } doReturn mockBitmapInfo
        }

        val entry =
            sut.getIcon(
                createTask(
                    packageName = UNALLOWLISTED_PACKAGE,
                    taskDescription =
                        createTaskDescription(rawIcon = mockRawIcon, label = CUSTOM_LABEL),
                )
            )

        verify(mockIconLoadRequest).getIcon(any<ActivityInfo>())
        verify(mockIconFactory).createBadgedIconBitmap(eq(mockDrawable), any())
        assertThat(entry.title).isEqualTo(DEFAULT_LABEL)
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagEnabled_rawIconLoadReturnsNull_fallsBackToPackageIcon() = runTest {
        val mockRawIcon = mock<Icon>()
        mockRawIcon.stub { on { loadDrawable(any()) } doReturn null }

        mockIconFactory.stub {
            on { createBadgedIconBitmap(eq(mockDrawable), any()) } doReturn mockBitmapInfo
        }

        sut.getIcon(createTask(taskDescription = createTaskDescription(rawIcon = mockRawIcon)))

        verify(mockIconLoadRequest).getIcon(any<ActivityInfo>())
        verify(mockIconFactory).createBadgedIconBitmap(eq(mockDrawable), any())
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagEnabled_hasBadge_appliesBadgeInfo() = runTest {
        val mockRawIcon = mock<Icon>()
        val mockBadgeIcon = mock<Icon>()
        val rawDrawable = mock<FastBitmapDrawable>()
        val badgeDrawable = mock<Drawable>()
        mockRawIcon.stub { on { loadDrawable(any()) } doReturn rawDrawable }
        mockBadgeIcon.stub { on { loadDrawable(any()) } doReturn badgeDrawable }

        val mockMainBitmapInfo = mock<BitmapInfo>()
        val mockBadgeBitmapInfo = mock<BitmapInfo>()
        val mockBadgedResult =
            mock<BitmapInfo>().stub {
                on { newIcon(any(), any(), anyOrNull()) } doReturn rawDrawable
            }

        mockIconFactory.stub {
            on { createBadgedIconBitmap(eq(rawDrawable), any()) } doReturn mockMainBitmapInfo
            on { createBadgedIconBitmap(eq(badgeDrawable), any()) } doReturn mockBadgeBitmapInfo
        }
        mockMainBitmapInfo.stub {
            on { withBadgeInfo(eq(mockBadgeBitmapInfo)) } doReturn mockBadgedResult
        }

        sut.getIcon(
            createTask(
                taskDescription =
                    createTaskDescription(rawIcon = mockRawIcon, badge = mockBadgeIcon)
            )
        )

        verify(mockMainBitmapInfo).withBadgeInfo(eq(mockBadgeBitmapInfo))
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagEnabled_badgeLoadReturnsNull_doesNotApplyBadge() = runTest {
        val mockRawIcon = mock<Icon>()
        val mockBadgeIcon = mock<Icon>()
        val rawDrawable = mock<FastBitmapDrawable>()
        mockRawIcon.stub { on { loadDrawable(any()) } doReturn rawDrawable }
        mockBadgeIcon.stub { on { loadDrawable(any()) } doReturn null }

        val mockMainBitmapInfo =
            mock<BitmapInfo>().stub {
                on { newIcon(any(), any(), anyOrNull()) } doReturn rawDrawable
            }
        mockIconFactory.stub {
            on { createBadgedIconBitmap(eq(rawDrawable), any()) } doReturn mockMainBitmapInfo
        }

        sut.getIcon(
            createTask(
                taskDescription =
                    createTaskDescription(rawIcon = mockRawIcon, badge = mockBadgeIcon)
            )
        )

        verify(mockMainBitmapInfo, never()).withBadgeInfo(any())
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagEnabled_loadTaskDescriptionIconReturnsNull_fallsBackToPackageIcon() = runTest {
        mockIconFactory.stub {
            on { createBadgedIconBitmap(eq(mockDrawable), any()) } doReturn mockBitmapInfo
        }

        taskDescriptionStatic
            .whenever {
                ActivityManager.TaskDescription.loadTaskDescriptionIcon(
                    eq(BAD_ICON_FILENAME),
                    anyInt(),
                )
            }
            .thenReturn(null)

        sut.getIcon(
            createTask(
                taskDescription =
                    mock<ActivityManager.TaskDescription>().stub {
                        on { getRawIcon() } doReturn null
                        on { iconFilename } doReturn BAD_ICON_FILENAME
                        on { primaryColor } doReturn PRIMARY_COLOR
                    }
            )
        )

        verify(mockIconLoadRequest).getIcon(any<ActivityInfo>())
        verify(mockIconFactory).createBadgedIconBitmap(eq(mockDrawable), any())
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagEnabled_emptyTaskDescriptionLabel_fallsBackToActivityInfoLabel() = runTest {
        mockIconFactory.stub { on { createBadgedIconBitmap(any(), any()) } doReturn mockBitmapInfo }

        val taskDesc = createTaskDescription(label = "")

        val entry = sut.getIcon(createTask(taskDescription = taskDesc))
        assertThat(entry.title).isEqualTo(DEFAULT_LABEL)
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun getIcon_flagEnabled_activityInfoNull_returnsDefaultIcon() = runTest {
        val mockPackageManagerWrapper =
            mock<PackageManagerWrapper>().stub {
                on { getActivityInfo(any(), any()) } doReturn null
            }
        packageManagerWrapperStatic
            .whenever { PackageManagerWrapper.getInstance() }
            .thenReturn(mockPackageManagerWrapper)

        mockIconCache.stub { on { getDefaultIcon(any()) } doReturn mockBitmapInfo }

        val entry = sut.getIcon(createTask(taskDescription = null))
        verify(mockIconCache).getDefaultIcon(any())
        assertThat(entry.title).isEmpty()
        assertThat(entry.icon).isNotNull()
    }

    @Test
    @EnableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun shouldUseTaskDescription_flagEnabled_returnsTrueOnlyForAllowlistedPackage() {
        assertThat(sut.shouldUseTaskDescription(TEST_PACKAGE)).isTrue()
        assertThat(sut.shouldUseTaskDescription(UNALLOWLISTED_PACKAGE)).isFalse()
        assertThat(sut.shouldUseTaskDescription(null as String?)).isFalse()
    }

    @Test
    @DisableFlags(Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    fun shouldUseTaskDescription_flagDisabled_alwaysReturnsFalse() {
        assertThat(sut.shouldUseTaskDescription(TEST_PACKAGE)).isFalse()
        assertThat(sut.shouldUseTaskDescription(null as String?)).isFalse()
    }

    companion object {
        private const val PRIMARY_COLOR = 0xFFFF0000.toInt()
        private const val TEST_PACKAGE = "pkg"
        private const val UNALLOWLISTED_PACKAGE = "com.unallowed.app"
        private const val CUSTOM_LABEL = "Custom Task Description Label"
        private const val DEFAULT_LABEL = "Mock Content Description"
        private const val TEST_ICON_FILENAME = "test_icon_filename"
        private const val BAD_ICON_FILENAME = "bad_filename"
    }
}
