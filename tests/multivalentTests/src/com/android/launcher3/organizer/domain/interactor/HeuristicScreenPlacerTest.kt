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
import android.graphics.Point
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.util.CellAndSpan
import com.android.launcher3.organizer.domain.model.Template
import com.android.launcher3.organizer.domain.model.TemplateItem
import com.android.launcher3.organizer.domain.model.Topic
import com.android.launcher3.organizer.domain.model.TopicClassifiedItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION

@RunWith(AndroidJUnit4::class)
class HeuristicScreenPlacerTest {

    private val context: Context = mock()
    private val gridSize = Point(4, 5)
    private val idp = mock<InvariantDeviceProfile>().apply {
        numColumns = gridSize.x
        numRows = gridSize.y
    }
    private lateinit var placer: HeuristicScreenPlacer

    @Before
    fun setup() {
        placer = HeuristicScreenPlacer(context, idp)
    }

    @Test
    fun placeItemsIntoMatchingSlots() {
        val item1 = createClassifiedItem(1, LauncherSettings.Favorites.ITEM_TYPE_APPLICATION)
        val item2 = createClassifiedItem(2, LauncherSettings.Favorites.ITEM_TYPE_APPLICATION)
        val widget = createClassifiedItem(3, LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET, 2, 2)
        val items = listOf(item1, item2, widget)

        val template =
            Template(
                listOf(
                    TemplateItem(
                        CellAndSpan(0, 0, 1, 1),
                        LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                    ),
                    TemplateItem(
                        CellAndSpan(1, 0, 1, 1),
                        LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                    ),
                    TemplateItem(
                        CellAndSpan(0, 1, 2, 2),
                        LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET,
                    ),
                )
            )

        val screens = placer.place(items, listOf(template))

        assertEquals(1, screens.size)
        val expected =
            listOf(
                CellAndSpan(0, 0, 1, 1) to 1,
                CellAndSpan(1, 0, 1, 1) to 2,
                CellAndSpan(0, 1, 2, 2) to 3,
            )
        GeneratorTestHelper.verifyLayout(screens[0], gridSize, expected)
    }

    @Test
    fun reuseItemsAcrossMultipleScreens() {
        val item = createClassifiedItem(1, LauncherSettings.Favorites.ITEM_TYPE_APPLICATION)
        val items = listOf(item)

        val template =
            Template(
                listOf(
                    TemplateItem(
                        CellAndSpan(0, 0, 1, 1),
                        LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                    )
                )
            )

        // Provide two templates to allow two screens to be generated
        val screens = placer.place(items, listOf(template, template))

        assertEquals(2, screens.size)
        assertEquals(1, screens[0].size)
        assertEquals(1, screens[0][0].id)
        assertEquals(0, screens[0][0].screenId)

        assertEquals(1, screens[1].size)
        assertEquals(1, screens[1][0].id)
        assertEquals(1, screens[1][0].screenId)
    }

    @Test
    fun doNotReuseItemOnSameScreen() {
        val item = createClassifiedItem(1, LauncherSettings.Favorites.ITEM_TYPE_APPLICATION)
        val items = listOf(item)

        val template =
            Template(
                listOf(
                    TemplateItem(
                        CellAndSpan(0, 0, 1, 1),
                        LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                    ),
                    TemplateItem(
                        CellAndSpan(1, 0, 1, 1),
                        LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                    ),
                )
            )

        val screens = placer.place(items, listOf(template))

        assertEquals(1, screens.size)
        assertEquals(
            "Only one item should be placed even if two slots are available",
            1,
            screens[0].size,
        )
    }

    @Test
    fun respectTemplateCountLimit() {
        val item = createClassifiedItem(1, LauncherSettings.Favorites.ITEM_TYPE_APPLICATION)
        val template =
            Template(
                listOf(
                    TemplateItem(
                        CellAndSpan(0, 0, 1, 1),
                        LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                    )
                )
            )

        val screens = placer.place(listOf(item), listOf(template))

        assertEquals(1, screens.size)
    }

    @Test
    fun handleEmptyInputs() {
        val item = createClassifiedItem(1, LauncherSettings.Favorites.ITEM_TYPE_APPLICATION)
        val template = Template(emptyList())

        assertTrue(placer.place(emptyList(), listOf(template)).isEmpty())
        assertTrue(placer.place(listOf(item), emptyList()).isEmpty())
        assertTrue(placer.place(emptyList(), listOf(template)).isEmpty())
    }

    @Test
    fun placeFolder_withMultipleTopics_picksFirstTopicWithEnoughItems() {
        val newsTopic = Topic("NEWS", 1)
        val gamesTopic = Topic("GAMES", 2)
        val socialTopic = Topic("SOCIAL", 3)

        whenever(context.getString(1)).thenReturn("News")
        whenever(context.getString(2)).thenReturn("Games")
        whenever(context.getString(3)).thenReturn("Social")

        val newsItems =
            (1..3).map {
                createClassifiedItem(
                    it,
                    LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                    topic = newsTopic,
                )
            }
        val gamesItems =
            (4..5).map {
                createClassifiedItem(
                    it,
                    LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                    topic = gamesTopic,
                )
            }
        val socialItems =
            listOf(
                createClassifiedItem(
                    6,
                    LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                    topic = socialTopic,
                )
            )

        // The order in the list determines the grouping order in HeuristicScreenPlacer.
        val itemsToPlace = newsItems + gamesItems + socialItems

        val templateItems =
            listOf(
                TemplateItem(CellAndSpan(0, 0, 1, 1), LauncherSettings.Favorites.ITEM_TYPE_FOLDER)
            )
        val templates = listOf(Template(templateItems))

        val result = placer.place(itemsToPlace, templates)

        assertEquals(1, result.size)
        val screen = result[0]
        assertEquals(1, screen.size)

        val folder = screen[0] as FolderInfo
        assertEquals("News", folder.title)
        assertEquals(3, folder.getContents().size)
        assertTrue(folder.getContents().all { it.id in 1..3 })
    }

    @Test
    fun placeFolder_notEnoughItems_doesNotPlaceFolder() {
        // Setup: Only 1 item for each topic. MIN_FOLDER_ITEMS is 2.
        val itemsToPlace =
            listOf(
                createClassifiedItem(
                    1,
                    LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                    topic = Topic("SOCIAL", 0),
                ),
                createClassifiedItem(
                    2,
                    LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                    topic = Topic("GAMES", 0),
                ),
            )

        val templateItems =
            listOf(
                TemplateItem(CellAndSpan(0, 0, 1, 1), LauncherSettings.Favorites.ITEM_TYPE_FOLDER)
            )
        val templates = listOf(Template(templateItems))

        val result = placer.place(itemsToPlace, templates)

        assertEquals(1, result.size)
        val screen = result[0]
        assertTrue("No folder should be placed if requirements are not met", screen.isEmpty())
    }

    @Test
    fun placeFolder_tooManyItems_maxesOutAtFourAndPlacesRestElsewhere() {
        // Setup: 6 Games apps. Folder should take 4.
        // Template has 1 folder slot and 1 app slot.
        // The remaining 2 games apps should be available for the app slot.
        val gamesTopic = Topic("GAMES", 1)
        whenever(context.getString(1)).thenReturn("Games")

        val gamesItems =
            (1..6).map {
                createClassifiedItem(
                    it,
                    LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                    topic = gamesTopic,
                )
            }

        val templateItems =
            listOf(
                TemplateItem(CellAndSpan(0, 0, 1, 1), LauncherSettings.Favorites.ITEM_TYPE_FOLDER),
                TemplateItem(
                    CellAndSpan(1, 0, 1, 1),
                    LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                ),
            )
        val templates = listOf(Template(templateItems))

        val result = placer.place(gamesItems, templates)

        assertEquals(1, result.size)
        val screen = result[0]
        assertEquals(2, screen.size)

        val folder = screen.find { it is FolderInfo } as? FolderInfo
        val standaloneApp = screen.find { it !is FolderInfo }

        assertNotNull("Folder should be placed", folder)
        assertNotNull("Standalone app should be placed", standaloneApp)

        assertEquals("Folder should max out at 4 items", 4, folder?.getContents()?.size)

        // Items 1, 2, 3, 4 should be in the folder
        val folderIds = folder?.getContents()?.map { it.id }?.toSet()
        assertEquals(setOf(1, 2, 3, 4), folderIds)

        // Item 5 should be placed in the standalone app slot (it was the next available one)
        assertEquals(5, standaloneApp?.id)
    }

    private fun createClassifiedItem(
        id: Int,
        type: Int,
        spanX: Int = 1,
        spanY: Int = 1,
        topic: Topic = Topic("TEST", 0),
    ): TopicClassifiedItem {
        val info =
            if (type == LauncherSettings.Favorites.ITEM_TYPE_APPLICATION) {
                AppInfo(
                        ComponentName("pkg", "class$id"),
                        topic.id,
                        Process.myUserHandle(),
                        Intent(),
                    )
                    .apply {
                        this.id = id
                        this.spanX = spanX
                        this.spanY = spanY
                    }
            } else {
                ItemInfo().apply {
                    this.id = id
                    this.itemType = type
                    this.spanX = spanX
                    this.spanY = spanY
                }
            }
        return TopicClassifiedItem(info, topic)
    }

    @Test
    fun place_outOfBoundsItem_isSkipped() {
        val app1 = createClassifiedItem(1, LauncherSettings.Favorites.ITEM_TYPE_APPLICATION)
        val app2 = createClassifiedItem(2, LauncherSettings.Favorites.ITEM_TYPE_APPLICATION)
        val widget = createClassifiedItem(3, LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET, 2, 2)
        val items = listOf(app1, app2, widget)

        val template = Template(
            listOf(
                TemplateItem(
                    CellAndSpan(0, 0, 1, 1),
                    LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                ),
                TemplateItem(
                    CellAndSpan(4, 0, 2, 2),
                    LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET,
                ),
                TemplateItem(
                    CellAndSpan(0, 5, 1, 1),
                    LauncherSettings.Favorites.ITEM_TYPE_APPLICATION,
                )
            )
        )

        val screens = placer.place(items, listOf(template))

        assertEquals(1, screens.size)
        val placedItems = screens[0]
        assertEquals(1, placedItems.size)
        assertEquals(1, placedItems[0].id)
    }

    @Test
    fun place_negativeCoordinatesItem_isSkipped() {
        val app1 = createClassifiedItem(1, ITEM_TYPE_APPLICATION)
        val items = listOf(app1)

        val template = Template(
            listOf(
                TemplateItem(CellAndSpan(-1, 0, 1, 1), ITEM_TYPE_APPLICATION),
                TemplateItem(CellAndSpan(0, -1, 1, 1), ITEM_TYPE_APPLICATION)
            )
        )

        val screens = placer.place(items, listOf(template))

        assertEquals(1, screens.size)
        val placedItems = screens[0]
        assertEquals(0, placedItems.size)
    }
}
