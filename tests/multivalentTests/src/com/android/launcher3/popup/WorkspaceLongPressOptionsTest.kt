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

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.platform.test.rule.LimitDevicesRule
import android.platform.test.rule.SkipOnDeviceless
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.launcher3.Flags.FLAG_CONDO_PLANNER
import com.android.launcher3.Flags.FLAG_CONDO_PLANNER_JUST_OVERVIEW
import com.android.launcher3.Flags.FLAG_ENABLE_HOME_SCREEN_FILES_COPY_PASTE
import com.android.launcher3.Flags.FLAG_ENABLE_PAPERCUT_HIT_CONTEXT_MENU_CHANGES
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherState
import com.android.launcher3.R
import com.android.launcher3.Workspace
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.CanCopyOrMoveToHomeScreen
import com.android.launcher3.homescreenfiles.HomeScreenFilesUpdate
import com.android.launcher3.integration.util.LauncherActivityScenarioRule
import com.android.launcher3.integration.util.events.ActivityTestEvents.createStateWaiter
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.IGNORE
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ADD_NEW_APPS_TO_HOME_SCREEN_TOGGLE_DISABLED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ADD_NEW_APPS_TO_HOME_SCREEN_TOGGLE_ENABLED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_DESKTOP_MODE_TASKBAR_PINNED_TOGGLE_DISABLED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_DESKTOP_MODE_TASKBAR_PINNED_TOGGLE_ENABLED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_NOTIFICATION_DOT_TOGGLE_DISABLED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_NOTIFICATION_DOT_TOGGLE_ENABLED
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemCoordinates
import com.android.launcher3.popup.PopupCategory.SYSTEM_SHORTCUT
import com.android.launcher3.popup.WorkspaceLongPressOptions.HOME_SETTING_TOGGLE_TYPE
import com.android.launcher3.qsb.OSEManager
import com.android.launcher3.qsb.OSEManager.OSEInfo
import com.android.launcher3.testutil.rule.TestRules.overrideApplicationInActivity
import com.android.launcher3.util.ApiWrapper
import com.android.launcher3.util.Executors
import com.android.launcher3.util.MutableListenableRef
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.SettingsCache
import com.android.launcher3.util.TestUtil
import com.android.launcher3.util.rule.setFlags
import com.android.systemui.plugins.shared.LauncherOverlayManager
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.google.common.truth.Truth.assertWithMessage
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.Mock
import org.mockito.Mockito.doNothing
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.stub
import org.mockito.kotlin.stubbing
import org.mockito.kotlin.whenever

@SkipOnDeviceless
@MediumTest
@RunWith(AndroidJUnit4::class)
@MutatedComponent(target = LauncherAppComponent::class)
class WorkspaceLongPressOptionsTest {

    companion object {
        const val TAG = "WorkspaceLongPressOptionsTest"
        const val TEST_OSE_PKG = "com.test.ose"
    }

    @get:Rule val limitDevicesRule = LimitDevicesRule()
    @get:Rule val flags = SetFlagsRule()
    @get:Rule val mockito = MockitoJUnit.rule()
    @get:Rule val app = SandboxApplication().withModelDependency()
    @get:Rule val appOverride = overrideApplicationInActivity(app, mockito)
    @get:Rule val launcherActivity = LauncherActivityScenarioRule<Launcher>()

    @BindValue @Mock lateinit var apiWrapper: ApiWrapper
    @BindValue @Mock lateinit var fileOperationPackageProxy: FileOperationServiceProxy
    @BindValue @Mock lateinit var homeScreenFilesProvider: HomeScreenFilesProvider
    @BindValue @Mock lateinit var oseManager: OSEManager

    private val mockOseInfo = MutableListenableRef(OSEInfo(TEST_OSE_PKG))

    var targetContext: Context = getInstrumentation().targetContext

    @Before
    fun setUp() {
        whenever(homeScreenFilesProvider.onReady()).thenReturn(CompletableFuture())
        whenever(oseManager.oseInfo).thenReturn(mockOseInfo)
        app.initDaggerComponent(mutatedComponentBuilder())
    }

    @Test
    // All apps option is removed when the paperecut hit context menu flag is enabled.
    @DisableFlags(FLAG_ENABLE_PAPERCUT_HIT_CONTEXT_MENU_CHANGES)
    fun testLongPressAppsOption() {
        val allAppsStateWaiter = launcherActivity.createStateWaiter(LauncherState.ALL_APPS)
        launcherActivity.executeOnLauncher {
            val appsOption = findOption(it, R.string.all_apps_button_label)
            assertWithMessage("No option for apps found").that(appsOption).isNotNull()
            appsOption!!.popupAction.invoke(it, ItemInfo(), it.rootView)
        }
        allAppsStateWaiter.waitForSignal(TimeUnit.SECONDS.toMillis(10))
    }

    @Test
    fun testLongPressCreateNewFolderOptionWhenProviderCannotCreateNewFolder() {
        testLongPressCreateNewFolderOption(
            providerCanCreateNewFolder = false,
            expectCreateNewFolderOption = false,
        )
    }

    @Test
    fun testLongPressCreateNewFolderOptionWhenProviderCanCreateNewFolder() {
        testLongPressCreateNewFolderOption(
            providerCanCreateNewFolder = true,
            expectCreateNewFolderOption = true,
        )
    }

    private fun testLongPressCreateNewFolderOption(
        providerCanCreateNewFolder: Boolean,
        expectCreateNewFolderOption: Boolean,
    ) {
        // Mock home screen files provider.
        stubbing(homeScreenFilesProvider) {
            on { canCreateNewFolder() } doReturn providerCanCreateNewFolder
            on { createNewFolder(any()) } doReturn CompletableFuture()
        }

        val launcher = createMockLauncher(currentPage = 1)
        val ctx = launcher.wrapAroundContext()

        // Verify option (in-)existence and invoke if applicable.
        val createNewFolderOption = findOption(ctx, R.string.create_new_folder_button_text)
        if (!expectCreateNewFolderOption) {
            assertWithMessage("Option for create new folder found")
                .that(createNewFolderOption)
                .isNull()
        } else {
            assertWithMessage("No option for create new folder found")
                .that(createNewFolderOption)
                .isNotNull()
            createNewFolderOption!!.popupAction.invoke(launcher, ItemInfo(), mock())
            verify(homeScreenFilesProvider)
                .createNewFolder(
                    HomeScreenFilesUpdate.Extras.builder()
                        .findSpaceStartingFrom(WorkspaceItemCoordinates(launcher.currentScreenId))
                        .build()
                )
        }
    }

    @Test
    fun testLongPressPasteOptionWhenClipboardHasContentUri() {
        testLongPressPasteOption(
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = true,
            expectPasteOption = true,
        )
        testLongPressPasteOption(
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = false,
            expectPasteOption = false,
        )
    }

    @Test
    fun testLongPressPasteOptionWhenClipboardDoesNotContainContentUri() {
        testLongPressPasteOption(
            featureFlagIsEnabled = true,
            clipboardHasContentUri = false,
            providerCanCopyToHomeScreen = true,
            expectPasteOption = false,
        )
        testLongPressPasteOption(
            featureFlagIsEnabled = true,
            clipboardHasContentUri = false,
            providerCanCopyToHomeScreen = false,
            expectPasteOption = false,
        )
    }

    @Test
    fun testLongPressPasteOptionWhenFeatureFlagIsDisabled() {
        testLongPressPasteOption(
            featureFlagIsEnabled = false,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = true,
            expectPasteOption = false,
        )
    }

    // TODO(b/513324014): Mock [HomeScreenFilesUtils] interactions.
    private fun testLongPressPasteOption(
        featureFlagIsEnabled: Boolean,
        clipboardHasContentUri: Boolean,
        providerCanCopyToHomeScreen: Boolean,
        expectPasteOption: Boolean,
    ) {
        flags.setFlags(featureFlagIsEnabled, FLAG_ENABLE_HOME_SCREEN_FILES_COPY_PASTE)

        // Mock API wrapper.
        stubbing(apiWrapper) { on { hasContentUri(any()) } doReturn clipboardHasContentUri }

        val uriList = buildList {
            if (clipboardHasContentUri) {
                add(Uri.parse("content://foo/1"))
                add(Uri.parse("content://foo/2"))
            }
            add(Uri.parse("foo://bar/3"))
            add(Uri.parse("https://foo.com/4"))
        }

        // Mock clipboard.
        val clipDescription = mock<ClipDescription>()
        app.mockService(
            Context.CLIPBOARD_SERVICE,
            ClipboardManager::class.java,
            mock<ClipboardManager> {
                on { primaryClipDescription } doReturn clipDescription
                on { primaryClip } doReturn
                    ClipData.newPlainText("label", "text").apply {
                        uriList.map(ClipData::Item).forEach(::addItem)
                    }
            },
        )

        // Mock file operation service proxy.
        fileOperationPackageProxy.stub { on { isSupportedUntrusted(anyOrNull()) } doReturn true }

        // Mock home screen files provider.
        stubbing(homeScreenFilesProvider) {
            on { canCopyToHomeScreen() } doReturn providerCanCopyToHomeScreen
            on { canCopyToHomeScreen(anyOrNull(), anyOrNull()) } doAnswer
                {
                    if (providerCanCopyToHomeScreen) CanCopyOrMoveToHomeScreen.TRUE
                    else CanCopyOrMoveToHomeScreen.FALSE_STUB
                }
            on { copyToHomeScreen(anyOrNull(), any(), anyOrNull()) } doAnswer
                {
                    val size = it.getArgument<List<Uri>>(1).size
                    List(size) { CompletableFuture() }
                }
        }

        // Mock workspace.
        val workspace =
            mock<Workspace<*>> {
                on { currentPage } doReturn 1
                on { getScreenIdForPageIndex(any()) } doAnswer { it.getArgument<Int>(0) }
            }

        // Mock launcher.
        val launcher =
            mock<Launcher> {
                on { it.asContext() } doAnswer { it.mock as Context }
                on { it.applicationContext } doReturn app
                on { it.workspace } doReturn workspace
                on { it.resources } doReturn app.resources
                on { it.getString(any()) } doAnswer { app.getString(it.getArgument(0)) }
                on { it.getSystemService(any<Class<*>>()) } doAnswer
                    {
                        val clazz = it.getArgument<Class<*>>(0)
                        app.getSystemService(clazz)
                    }
            }

        // Verify option (in-)existence and invoke if applicable.
        val pasteOption = findOption(launcher, R.string.settings_paste_button_text)
        if (!expectPasteOption) {
            assertWithMessage("Option for paste found").that(pasteOption).isNull()
        } else {
            assertWithMessage("No option for paste found").that(pasteOption).isNotNull()
            pasteOption!!.popupAction.invoke(launcher, ItemInfo(), mock())

            val extras =
                HomeScreenFilesUpdate.Extras.builder()
                    .createPlaceholder(true)
                    .findSpaceStartingFrom(WorkspaceItemCoordinates(launcher.currentScreenId))
                    .build()

            verify(homeScreenFilesProvider)
                .copyToHomeScreen(
                    clipDescription,
                    uriList
                        .filter { it.scheme == ContentResolver.SCHEME_CONTENT }
                        .map { uri -> uri to extras },
                    relativeFolderPath = null,
                )
        }
    }

    @Test
    fun openWidgetPicker_safeMode_returnsFalse() {
        val mockContext = spy(targetContext)

        val pm = mock<PackageManager>()
        whenever(pm.isSafeMode()).thenReturn(true)
        whenever(mockContext.getPackageManager()).thenReturn(pm)

        var result = true
        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {
            result = WorkspaceLongPressOptions.openWidgetPicker(mockContext)
        }

        assertFalse(result)
        verify(mockContext, never()).startActivity(any())
    }

    @Test
    fun openWidgetPicker_notSafeMode_notActivity_startsHomeIntentWithExtra() {
        val mockContext = spy(targetContext)

        val pm = mock<PackageManager>()
        whenever(pm.isSafeMode()).thenReturn(false)
        whenever(mockContext.getPackageManager()).thenReturn(pm)
        whenever(mockContext.getPackageName()).thenReturn("com.test")

        doNothing().`when`(mockContext).startActivity(any())

        assertTrue(WorkspaceLongPressOptions.openWidgetPicker(mockContext))

        val intentCaptor = ArgumentCaptor.forClass(Intent::class.java)
        verify(mockContext).startActivity(intentCaptor.capture())

        val intent = intentCaptor.value
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertTrue(intent.hasCategory(Intent.CATEGORY_HOME))
        assertEquals("com.test", intent.`package`)
        assertTrue(intent.getBooleanExtra(Launcher.EXTRA_OPEN_WIDGET_PICKER, false))
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0)
    }

    @Test
    fun openWidgetPicker_notSafeMode_isActivity_startsActivityWithoutNewTaskFlag() {
        val mockActivity = mock<Activity>()

        val pm = mock<PackageManager>()
        whenever(pm.isSafeMode()).thenReturn(false)
        whenever(mockActivity.getPackageManager()).thenReturn(pm)
        whenever(mockActivity.getPackageName()).thenReturn("com.test")

        assertTrue(WorkspaceLongPressOptions.openWidgetPicker(mockActivity))

        val intentCaptor = ArgumentCaptor.forClass(Intent::class.java)
        verify(mockActivity).startActivity(intentCaptor.capture())

        val intent = intentCaptor.value
        assertEquals(Intent.ACTION_PICK, intent.action)
        assertEquals("com.test", intent.`package`)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) == 0)
    }

    @Test
    @DisableFlags(
        FLAG_ENABLE_PAPERCUT_HIT_CONTEXT_MENU_CHANGES,
        FLAG_CONDO_PLANNER,
        FLAG_CONDO_PLANNER_JUST_OVERVIEW,
    )
    fun testAllContextMenuItemLabels_condoPlannerDisabled_justOverviewDisabled() {
        doReturn(true).whenever(homeScreenFilesProvider).canCreateNewFolder()

        launcherActivity.executeOnLauncher { launcher ->
            val options = WorkspaceLongPressOptions.getAll(launcher)

            // TODO(b/513324014): add paste option when [HomeScreenFilesUtils] can be mocked.
            val expectedLabels =
                listOf(
                    launcher.getString(R.string.styles_wallpaper_button_text),
                    launcher.getString(R.string.widget_button_text),
                    launcher.getString(R.string.all_apps_button_label),
                    launcher.getString(R.string.settings_button_text),
                    launcher.getString(R.string.create_new_folder_button_text),
                )

            assertWithMessage(
                    "Menu items should match list exactly when both condo flags are disabled"
                )
                .that(options.map { it.label.getText(launcher) })
                .containsExactlyElementsIn(expectedLabels)
                .inOrder()
        }
    }

    @Test
    @DisableFlags(FLAG_ENABLE_PAPERCUT_HIT_CONTEXT_MENU_CHANGES, FLAG_CONDO_PLANNER_JUST_OVERVIEW)
    @EnableFlags(FLAG_CONDO_PLANNER)
    fun testAllContextMenuItemLabels_condoPlannerEnabled_justOverviewDisabled() {
        whenever(homeScreenFilesProvider.canCreateNewFolder()).thenReturn(true)

        launcherActivity.executeOnLauncher { launcher ->
            val options = WorkspaceLongPressOptions.getAll(launcher)

            // TODO(b/513324014): add paste option when [HomeScreenFilesUtils] can be mocked.
            val expectedLabels =
                listOf(
                    launcher.getString(R.string.styles_wallpaper_button_text),
                    launcher.getString(R.string.widget_button_text),
                    launcher.getString(R.string.all_apps_button_label),
                    launcher.getString(R.string.settings_folder_creation),
                    launcher.getString(R.string.settings_home_organizer),
                    launcher.getString(R.string.settings_button_text),
                    launcher.getString(R.string.create_new_folder_button_text),
                )

            assertWithMessage(
                    "Menu items should match legacy list exactly when condo planner is enabled"
                )
                .that(options.map { it.label.getText(launcher) })
                .containsExactlyElementsIn(expectedLabels)
                .inOrder()
        }
    }

    @Test
    @DisableFlags(FLAG_ENABLE_PAPERCUT_HIT_CONTEXT_MENU_CHANGES, FLAG_CONDO_PLANNER)
    @EnableFlags(FLAG_CONDO_PLANNER_JUST_OVERVIEW)
    fun testAllContextMenuItemLabels_condoPlannerDisabled_justOverviewEnabled() {
        whenever(homeScreenFilesProvider.canCreateNewFolder()).thenReturn(true)

        launcherActivity.executeOnLauncher { launcher ->
            val options = WorkspaceLongPressOptions.getAll(launcher)

            // TODO(b/513324014): add paste option when [HomeScreenFilesUtils] can be mocked.
            val expectedLabels =
                listOf(
                    launcher.getString(R.string.styles_wallpaper_button_text),
                    launcher.getString(R.string.widget_button_text),
                    launcher.getString(R.string.all_apps_button_label),
                    launcher.getString(R.string.settings_home_organizer),
                    launcher.getString(R.string.settings_button_text),
                    launcher.getString(R.string.create_new_folder_button_text),
                )

            assertWithMessage(
                    "Menu items should match list exactly when condo planner just overview is enabled"
                )
                .that(options.map { it.label.getText(launcher) })
                .containsExactlyElementsIn(expectedLabels)
                .inOrder()
        }
    }

    @Test
    @DisableFlags(FLAG_ENABLE_PAPERCUT_HIT_CONTEXT_MENU_CHANGES)
    @EnableFlags(FLAG_CONDO_PLANNER, FLAG_CONDO_PLANNER_JUST_OVERVIEW)
    fun testAllContextMenuItemLabels_condoPlannerEnabled_justOverviewEnabled() {
        whenever(homeScreenFilesProvider.canCreateNewFolder()).thenReturn(true)

        launcherActivity.executeOnLauncher { launcher ->
            val options = WorkspaceLongPressOptions.getAll(launcher)

            // TODO(b/513324014): add paste option when [HomeScreenFilesUtils] can be mocked.
            val expectedLabels =
                listOf(
                    launcher.getString(R.string.styles_wallpaper_button_text),
                    launcher.getString(R.string.widget_button_text),
                    launcher.getString(R.string.all_apps_button_label),
                    launcher.getString(R.string.settings_folder_creation),
                    launcher.getString(R.string.settings_home_organizer),
                    launcher.getString(R.string.settings_button_text),
                    launcher.getString(R.string.create_new_folder_button_text),
                )

            assertWithMessage(
                    "Menu items should match list exactly when condo planner overrides just overview"
                )
                .that(options.map { it.label.getText(launcher) })
                .containsExactlyElementsIn(expectedLabels)
                .inOrder()
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_PAPERCUT_HIT_CONTEXT_MENU_CHANGES)
    fun testAllContextMenuItemLabels() {
        whenever(homeScreenFilesProvider.canCreateNewFolder()).thenReturn(true)

        launcherActivity.executeOnLauncher { launcher ->
            val options = WorkspaceLongPressOptions.getAll(launcher)

            // TODO(b/513324014): add paste option when [HomeScreenFilesUtils] can be mocked.
            val expectedLabels =
                listOf(
                    launcher.getString(R.string.create_new_folder_button_text),
                    launcher.getString(R.string.browse_widgets),
                    launcher.getString(R.string.styles_wallpaper_button_text),
                    launcher.getString(R.string.notification_dots_service_title),
                    launcher.getString(R.string.add_new_apps_to_home_screen),
                    launcher.getString(R.string.always_show_taskbar),
                )

            assertWithMessage("Menu should have expected items with the correct labels")
                .that(options.map { it.label.getText(launcher) })
                .containsExactlyElementsIn(expectedLabels)
                .inOrder()
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_PAPERCUT_HIT_CONTEXT_MENU_CHANGES)
    fun testNotificationDotToggle() {
        launcherActivity.executeOnLauncher { launcher ->
            val option = findOption(launcher, R.string.notification_dots_service_title)
            assertWithMessage("Notification dot toggle should exist").that(option).isNotNull()
            assertEquals(R.drawable.ic_notifications_unread_filled, option!!.iconResId)
            assertEquals(R.string.notification_dots_service_title, option.id)
            assertEquals(SYSTEM_SHORTCUT, option.category)
            assertEquals(IGNORE, option.eventId)
            assertEquals(HOME_SETTING_TOGGLE_TYPE, option.type)

            val toggleState = option.toggleState
            assertWithMessage("ToggleState should be set").that(toggleState).isNotNull()
            assertEquals(LAUNCHER_NOTIFICATION_DOT_TOGGLE_ENABLED, toggleState!!.enableEventId)
            assertEquals(LAUNCHER_NOTIFICATION_DOT_TOGGLE_DISABLED, toggleState.disableEventId)

            val initialVal = toggleState.isChecked()
            assertEquals(
                SettingsCache.INSTANCE.get(launcher)
                    .getValue(SettingsCache.NOTIFICATION_BADGING_URI),
                initialVal,
            )

            option.popupAction.invoke(launcher, ItemInfo(), launcher.rootView)
            SettingsCache.INSTANCE.get(launcher)
                .onChange(true, SettingsCache.NOTIFICATION_BADGING_URI)
            val newVal = toggleState.isChecked()
            assertEquals(!initialVal, newVal)
            assertEquals(
                SettingsCache.INSTANCE.get(launcher)
                    .getValue(SettingsCache.NOTIFICATION_BADGING_URI),
                newVal,
            )

            // Restore
            option.popupAction.invoke(launcher, ItemInfo(), launcher.rootView)
            SettingsCache.INSTANCE.get(launcher)
                .onChange(true, SettingsCache.NOTIFICATION_BADGING_URI)
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_PAPERCUT_HIT_CONTEXT_MENU_CHANGES)
    fun testAddNewAppsToHomeScreenToggle() {
        launcherActivity.executeOnLauncher { launcher ->
            val option = findOption(launcher, R.string.add_new_apps_to_home_screen)
            assertWithMessage("Add new apps toggle should exist").that(option).isNotNull()
            assertEquals(R.drawable.ic_apps, option!!.iconResId)
            assertEquals(R.string.add_new_apps_to_home_screen, option.id)
            assertEquals(SYSTEM_SHORTCUT, option.category)
            assertEquals(IGNORE, option.eventId)
            assertEquals(HOME_SETTING_TOGGLE_TYPE, option.type)

            val toggleState = option.toggleState
            assertWithMessage("ToggleState should be set").that(toggleState).isNotNull()
            assertEquals(
                LAUNCHER_ADD_NEW_APPS_TO_HOME_SCREEN_TOGGLE_ENABLED,
                toggleState!!.enableEventId,
            )
            assertEquals(
                LAUNCHER_ADD_NEW_APPS_TO_HOME_SCREEN_TOGGLE_DISABLED,
                toggleState.disableEventId,
            )

            val initialVal = toggleState.isChecked()
            assertEquals(
                LauncherPrefs.get(launcher).get(LauncherPrefs.ADD_NEW_APPS_TO_HOME),
                initialVal,
            )

            option.popupAction.invoke(launcher, ItemInfo(), launcher.rootView)
            val newVal = toggleState.isChecked()
            assertEquals(!initialVal, newVal)
            assertEquals(
                LauncherPrefs.get(launcher).get(LauncherPrefs.ADD_NEW_APPS_TO_HOME),
                newVal,
            )

            // Restore
            option.popupAction.invoke(launcher, ItemInfo(), launcher.rootView)
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_PAPERCUT_HIT_CONTEXT_MENU_CHANGES)
    fun testAlwaysShowTaskbarToggle() {
        launcherActivity.executeOnLauncher { launcher ->
            val option = findOption(launcher, R.string.always_show_taskbar)
            assertWithMessage("Always show taskbar toggle should exist").that(option).isNotNull()
            assertEquals(R.drawable.ic_visibility_filled, option!!.iconResId)
            assertEquals(R.string.always_show_taskbar, option.id)
            assertEquals(SYSTEM_SHORTCUT, option.category)
            assertEquals(IGNORE, option.eventId)
            assertEquals(HOME_SETTING_TOGGLE_TYPE, option.type)

            val toggleState = option.toggleState
            assertWithMessage("ToggleState should be set").that(toggleState).isNotNull()
            assertEquals(
                LAUNCHER_DESKTOP_MODE_TASKBAR_PINNED_TOGGLE_ENABLED,
                toggleState!!.enableEventId,
            )
            assertEquals(
                LAUNCHER_DESKTOP_MODE_TASKBAR_PINNED_TOGGLE_DISABLED,
                toggleState.disableEventId,
            )

            val initialVal = toggleState.isChecked()
            assertEquals(
                LauncherPrefs.get(launcher).get(LauncherPrefs.TASKBAR_PINNING_IN_DESKTOP_MODE),
                initialVal,
            )

            option.popupAction.invoke(launcher, ItemInfo(), launcher.rootView)
            val newVal = toggleState.isChecked()
            assertEquals(!initialVal, newVal)
            assertEquals(
                LauncherPrefs.get(launcher).get(LauncherPrefs.TASKBAR_PINNING_IN_DESKTOP_MODE),
                newVal,
            )

            // Restore
            option.popupAction.invoke(launcher, ItemInfo(), launcher.rootView)
        }
    }

    @Test
    fun testLongPressOverlayTargetOption_whenA11yTargetsDisabled_optionNotAdded() {
        val ctx = createMockLauncher(currentPage = 0, hasOverlay = true).wrapAroundContext()

        val optionDefault = findOption(ctx, R.string.scroll_to_minus_one_action)
        val optionExplicitFalse =
            findOption(ctx, R.string.scroll_to_minus_one_action, addA11yTargets = false)

        assertWithMessage("Overlay target should not be added by default")
            .that(optionDefault)
            .isNull()
        assertWithMessage("Overlay target should not be added when addA11yTargets is false")
            .that(optionExplicitFalse)
            .isNull()
    }

    @Test
    fun testLongPressOverlayTargetOption_whenContextNotLauncher_optionNotAdded() {
        val option = findOption(app, R.string.scroll_to_minus_one_action, addA11yTargets = true)

        assertWithMessage("Overlay target should not be added when context is not Launcher")
            .that(option)
            .isNull()
    }

    @Test
    fun testLongPressOverlayTargetOption_whenCurrentPageGreaterThanZero_optionNotAdded() {
        val ctx = createMockLauncher(currentPage = 1, hasOverlay = true).wrapAroundContext()

        val option = findOption(ctx, R.string.scroll_to_minus_one_action, addA11yTargets = true)
        assertWithMessage("Overlay target should not be added when currentPage > 0")
            .that(option)
            .isNull()
    }

    @Test
    fun testLongPressOverlayTargetOption_whenNoOverlay_optionNotAdded() {
        val ctx = createMockLauncher(currentPage = 0, hasOverlay = false).wrapAroundContext()

        val option = findOption(ctx, R.string.scroll_to_minus_one_action, addA11yTargets = true)
        assertWithMessage("Overlay target should not be added when workspace has no overlay")
            .that(option)
            .isNull()
    }

    @Test
    fun testLongPressOverlayTargetOption_whenValid_optionAddedAndOpensOverlay() {
        val mockOverlayManager = mock<LauncherOverlayManager>()
        val launcher =
            createMockLauncher(
                currentPage = 0,
                hasOverlay = true,
                overlayManager = mockOverlayManager,
            )
        val ctx = launcher.wrapAroundContext()
        val option = findOption(ctx, R.string.scroll_to_minus_one_action, addA11yTargets = true)

        assertWithMessage("Overlay target option should exist").that(option).isNotNull()
        assertEquals(R.string.scroll_to_minus_one_action, option!!.id)
        assertEquals(R.drawable.ic_chevron_start, option.iconResId)
        assertEquals(SYSTEM_SHORTCUT, option.category)
        assertEquals(IGNORE, option.eventId)
        assertEquals(HOME_SETTING_TOGGLE_TYPE, option.type)

        option.popupAction.invoke(launcher, ItemInfo(), mock())
        verify(mockOverlayManager).openOverlay()
    }

    private fun createMockLauncher(
        currentPage: Int = 0,
        hasOverlay: Boolean = true,
        overlayManager: LauncherOverlayManager = mock(),
    ): Launcher {
        val workspace =
            mock<Workspace<*>> {
                on { this.currentPage } doReturn currentPage
                on { this.hasOverlay() } doReturn hasOverlay
                on { getScreenIdForPageIndex(any()) } doAnswer { it.getArgument<Int>(0) }
            }
        return mock<Launcher> {
            on { it.applicationContext } doReturn app
            on { it.workspace } doReturn workspace
            on { it.resources } doReturn app.resources
            on { it.overlayManager } doReturn overlayManager
        }
    }

    private fun Launcher.wrapAroundContext() =
        spy(ContextWrapper(app)) { on { it.baseContext } doReturn this@wrapAroundContext }

    private fun findOption(context: Context, id: Int, addA11yTargets: Boolean = false): PopupData? =
        WorkspaceLongPressOptions.getAll(context, addA11yTargets).find { it.id == id }

    private val Launcher.currentScreenId
        get() = workspace.run { getScreenIdForPageIndex(currentPage) }
}
