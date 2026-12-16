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

package com.android.launcher3.organizer.domain.interactor

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.R
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.AppsListData
import com.android.launcher3.model.repository.AppsListRepository
import com.android.launcher3.organizer.data.repository.WidgetPreviewRepository
import com.android.launcher3.organizer.domain.model.Topic
import com.android.launcher3.organizer.data.repository.DefaultTopicProvider
import com.android.launcher3.organizer.data.PackageManagerItemInfoClassifier
import com.android.launcher3.util.ListenableRef
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo
import com.android.launcher3.workspacefunctions.testing.FakeLauncherAppWidgetProviderInfo
import com.android.launcher3.LauncherSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class ScreenCreationTest {

    private val launcherApps: LauncherApps = mock()
    private val activityInfoMap = mutableMapOf<ComponentName, LauncherActivityInfo>()

    @get:Rule val context = SandboxApplication()

    private val appsListRepository: AppsListRepository = mock()
    private val appsListStateRef: ListenableRef<AppsListData> = mock()
    private val widgetPreviewRepository: WidgetPreviewRepository = mock()
    private lateinit var idp: InvariantDeviceProfile
    private val appsList = mutableListOf<AppInfo>()
    // TODO(b/498022436): we need to populate this on the tests but LauncherAppWidgetProviderInfo
    // requires the Launcher context to be created. I need to either mock all of that to create the
    // LauncherAppWidgetProviderInfo or mock all the getters of LauncherAppWidgetProviderInfo for
    // what we need.
    private val widgetList = mutableListOf<LauncherAppWidgetProviderInfo>()
    private lateinit var topicProvider: TopicProvider

    @Before
    fun setup() {
        idp = InvariantDeviceProfile.INSTANCE[context]
        idp.numColumns = 4
        idp.numRows = 5

        context.mockService(Context.LAUNCHER_APPS_SERVICE, LauncherApps::class.java, launcherApps)

        whenever(launcherApps.resolveActivity(any(), any())).thenAnswer { invocation ->
            val intent = invocation.arguments[0] as Intent
            activityInfoMap[intent.component]
        }

        runBlocking {
            whenever(widgetPreviewRepository.getAvailableWidgets()).doSuspendableAnswer {
                widgetList.toList()
            }
        }
        whenever(appsListRepository.appsListStateRef).thenReturn(appsListStateRef)
        whenever(appsListStateRef.value).thenAnswer { AppsListData(appsList.toTypedArray(), 0) }

        topicProvider = DefaultTopicProvider()
    }

    @Test
    fun testScreenCreationFlow() = runBlocking {
        val topics = topicProvider.getTopics()
        val gamesTopic = topics.find { it.id == "GAMES" }!!

        // Setup items (need at least 4 games to meet Minimalist threshold of 4 apps)
        val item1 = createAppInfo(1, "Game 1", "pkg.game1")
        val item2 = createAppInfo(2, "Social 1", "pkg.social1")
        val item3 = createAppInfo(3, "Game 2", "pkg.game2")
        val item4 = createAppInfo(4, "Game 3", "pkg.game3")
        val item5 = createAppInfo(5, "Game 4", "pkg.game4")
        appsList.clear()
        appsList.addAll(listOf(item1, item2, item3, item4, item5))

        // Mock categories
        mockAppCategory(1, "pkg.game1", ApplicationInfo.CATEGORY_GAME)
        mockAppCategory(2, "pkg.social1", ApplicationInfo.CATEGORY_SOCIAL)
        mockAppCategory(3, "pkg.game2", ApplicationInfo.CATEGORY_GAME)
        mockAppCategory(4, "pkg.game3", ApplicationInfo.CATEGORY_GAME)
        mockAppCategory(5, "pkg.game4", ApplicationInfo.CATEGORY_GAME)

        // Create session
        val classifier = PackageManagerItemInfoClassifier(context)
        val templateGenerator = PresetTemplateGenerator()
        val placer = HeuristicScreenPlacer(context, idp)
        val session =
            ScreenCreationSession(
                context,
                appsListRepository,
                widgetPreviewRepository,
                idp,
                classifier,
                topicProvider,
                templateGenerator,
                placer,
            )

        // 1. Classification
        val classifiedItems = session.startClassification()
        assertEquals(5, classifiedItems.size)

        // 2. Generation
        val result = session.startGeneration(classifiedItems, listOf(gamesTopic))
        val screens = (result as CreationSession.GenerationResult.Screens).pages

        // PresetTemplateGenerator generates 3 templates.
        // HeuristicScreenPlacer tries to place items into them.
        assertTrue("Should have generated screens", screens.isNotEmpty())

        // Verify that the game app is in the generated screens
        val allPlacedItems = screens.flatten()
        val hasGame = allPlacedItems.any { it.getTargetPackage() == "pkg.game1" }
        assertTrue("Game 1 should be placed", hasGame)

        // Verify that social app is NOT placed if only "GAMES" topic is selected
        val hasSocial = allPlacedItems.any { it.getTargetPackage() == "pkg.social1" }
        assertTrue("Social 1 should NOT be placed", !hasSocial)
    }

    private fun createAppInfo(id: Int, title: String, packageName: String): AppInfo {
        val componentName = ComponentName(packageName, "Activity$id")
        val intent = Intent(Intent.ACTION_MAIN).setComponent(componentName)
        return AppInfo(componentName, title, mock(), mock()).apply { this.intent = intent }
    }

    private fun mockAppCategory(id: Int, packageName: String, category: Int) {
        val applicationInfo =
            ApplicationInfo().apply {
                this.category = category
                this.packageName = packageName
            }
        val launcherActivityInfo: LauncherActivityInfo = mock {
            on { getApplicationInfo() } doReturn applicationInfo
        }
        activityInfoMap[ComponentName(packageName, "Activity$id")] = launcherActivityInfo
    }

    private fun createWidgetProviderInfo(
        packageName: String,
        className: String,
        spanX: Int,
        spanY: Int
    ): LauncherAppWidgetProviderInfo {
        return FakeLauncherAppWidgetProviderInfo.create(
            context,
            ComponentName(packageName, className),
            spanX,
            spanY
        )
    }

    @Test
    fun testScreenCreationFlow_withMultipleWidgets() = runBlocking {
        val topics = topicProvider.getTopics()
        val gamesTopic = topics.find { it.id == "GAMES" }!!

        // Setup 3 apps to match the widgets' packages
        val app1 = createAppInfo(1, "Game 1", "pkg.game1")
        val app2 = createAppInfo(2, "Game 2", "pkg.game2")
        val app3 = createAppInfo(3, "Game 3", "pkg.game3")
        appsList.clear()
        appsList.addAll(listOf(app1, app2, app3))

        // Mock categories for these apps so they are classified under GAMES
        mockAppCategory(1, "pkg.game1", ApplicationInfo.CATEGORY_GAME)
        mockAppCategory(2, "pkg.game2", ApplicationInfo.CATEGORY_GAME)
        mockAppCategory(3, "pkg.game3", ApplicationInfo.CATEGORY_GAME)

        // Setup 3 widgets: two 2x2 and one 4x2
        val widget1 = createWidgetProviderInfo("pkg.game1", "Widget1", 2, 2)
        val widget2 = createWidgetProviderInfo("pkg.game2", "Widget2", 2, 2)
        val widget3 = createWidgetProviderInfo("pkg.game3", "Widget3", 4, 2)
        widgetList.clear()
        widgetList.addAll(listOf(widget1, widget2, widget3))

        // Create session
        val classifier = PackageManagerItemInfoClassifier(context)
        val templateGenerator = PresetTemplateGenerator()
        val placer = HeuristicScreenPlacer(context, idp)
        val session =
            ScreenCreationSession(
                context,
                appsListRepository,
                widgetPreviewRepository,
                idp,
                classifier,
                topicProvider,
                templateGenerator,
                placer,
            )

        // 1. Classification
        val classifiedItems = session.startClassification()
        // Expect 3 apps + 3 widgets = 6 items
        assertEquals(6, classifiedItems.size)

        // 2. Generation
        val result = session.startGeneration(
            classifiedItems,
            listOf(gamesTopic)
        )
        val screens =
            (result as CreationSession.GenerationResult.Screens).pages

        assertTrue("Should have generated screens", screens.isNotEmpty())

        assertEquals("Should have generated 2 screens", 2, screens.size)

        // Screen 0: Balanced template (two 2x2 widgets)
        val screen0Widgets = screens[0].filter {
            it.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET
        }
        assertEquals("Screen 0 should have 2 widgets", 2, screen0Widgets.size)
        assertTrue(
            "Screen 0 should have Widget 1",
            screen0Widgets.any {
                it.getTargetPackage() == "pkg.game1" && it.spanX == 2 && it.spanY == 2
            }
        )
        assertTrue(
            "Screen 0 should have Widget 2",
            screen0Widgets.any {
                it.getTargetPackage() == "pkg.game2" && it.spanX == 2 && it.spanY == 2
            }
        )

        // Screen 1: Maximalist template (two 2x2 widgets and one 4x2 widget)
        val screen1Widgets = screens[1].filter {
            it.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET
        }
        assertEquals("Screen 1 should have 3 widgets", 3, screen1Widgets.size)
        assertTrue(
            "Screen 1 should have Widget 1",
            screen1Widgets.any {
                it.getTargetPackage() == "pkg.game1" && it.spanX == 2 && it.spanY == 2
            }
        )
        assertTrue(
            "Screen 1 should have Widget 2",
            screen1Widgets.any {
                it.getTargetPackage() == "pkg.game2" && it.spanX == 2 && it.spanY == 2
            }
        )
        assertTrue(
            "Screen 1 should have Widget 3",
            screen1Widgets.any {
                it.getTargetPackage() == "pkg.game3" && it.spanX == 4 && it.spanY == 2
            }
        )
    }
}
