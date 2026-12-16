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

import android.graphics.Point
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FOLDER
import com.android.launcher3.util.CellAndSpan
import com.android.launcher3.organizer.domain.model.Template
import com.android.launcher3.organizer.domain.model.TemplateGenerationParams
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import kotlin.random.Random

@SmallTest
@RunWith(AndroidJUnit4::class)
class PresetTemplateGeneratorTest {

    private val generator = PresetTemplateGenerator()

    private fun assertCellAndSpan(actual: CellAndSpan, expected: CellAndSpan) {
        assertThat(actual.cellX).isEqualTo(expected.cellX)
        assertThat(actual.cellY).isEqualTo(expected.cellY)
        assertThat(actual.spanX).isEqualTo(expected.spanX)
        assertThat(actual.spanY).isEqualTo(expected.spanY)
    }

    private fun mockRandomDecision(value: Boolean) {
        val mockRandom = mock<Random>()
        whenever(mockRandom.nextBoolean()).thenReturn(value)
        generator.random = mockRandom
    }

    private fun createParams(
        widgets: List<Pair<Int, Int>> = emptyList(),
        appsCount: Int = 0,
        n: Int = 3,
        gridSize: Point = Point(4, 5)
    ) = TemplateGenerationParams(
        n = n,
        gridSize = gridSize,
        availableWidgetSpans = widgets,
        availableAppCount = appsCount,
        topicId = "test"
    )

    @Test
    fun generateTemplates_minimalist_notEnoughApps() = runBlocking {
        val params = createParams(appsCount = 1)
        val templates = generator.generateTemplates(params)
        assertThat(templates).isEmpty()
    }

    @Test
    fun generateTemplates_minimalist_only_enoughAppsNoWidgets() = runBlocking {
        val params = createParams(appsCount = 4)
        val templates = generator.generateTemplates(params)
        assertThat(templates).hasSize(1)

        val template = templates[0]
        val appSlots = template.items.filter { it.itemTypeId == ITEM_TYPE_APPLICATION }
        assertThat(appSlots).hasSize(4)

        val sortedAppSlots = appSlots.sortedBy { it.rank }
        assertCellAndSpan(sortedAppSlots[0].cellAndSpan, CellAndSpan(3, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[3].cellAndSpan, CellAndSpan(0, 4, 1, 1))

        for (i in 0..3) {
            assertThat(sortedAppSlots[i].rank).isEqualTo(i + 1)
        }
    }

    @Test
    fun generateTemplates_balanced_oneWidget() = runBlocking {
        val params = createParams(widgets = listOf(2 to 2), appsCount = 8)
        val templates = generator.generateTemplates(params)
        assertThat(templates).hasSize(2) // Minimalist and Balanced

        val balancedTemplate = templates.find { template ->
            template.items.any { it.itemTypeId == ITEM_TYPE_APPWIDGET }
        }
        assertThat(balancedTemplate).isNotNull()

        val widgetSlot = balancedTemplate!!.items
            .find { it.itemTypeId == ITEM_TYPE_APPWIDGET }!!
        assertCellAndSpan(widgetSlot.cellAndSpan, CellAndSpan(2, 0, 2, 2))

        val appSlots = balancedTemplate.items.filter { it.itemTypeId == ITEM_TYPE_APPLICATION }
        assertThat(appSlots).hasSize(8)

        val sortedAppSlots = appSlots.sortedBy { it.rank }
        assertCellAndSpan(sortedAppSlots[0].cellAndSpan, CellAndSpan(3, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[3].cellAndSpan, CellAndSpan(0, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[4].cellAndSpan, CellAndSpan(3, 3, 1, 1))
        assertCellAndSpan(sortedAppSlots[7].cellAndSpan, CellAndSpan(0, 3, 1, 1))

        for (i in 0..7) {
            assertThat(sortedAppSlots[i].rank).isEqualTo(i + 1)
        }
    }

    @Test
    fun generateTemplates_balanced_twoWidgets_standard() = runBlocking {
        mockRandomDecision(true)
        val params = createParams(widgets = listOf(2 to 2, 2 to 2), appsCount = 6)
        val templates = generator.generateTemplates(params)

        // Expect 2 templates: Minimalist and
        // de-duplicated 2-widget layout
        assertThat(templates).hasSize(2)

        val balancedTemplate = templates.find { template ->
            template.items.count { it.itemTypeId == ITEM_TYPE_APPWIDGET } == 2
        }
        assertThat(balancedTemplate).isNotNull()

        val widgetSlots = balancedTemplate!!.items
            .filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
            .sortedBy { it.cellAndSpan.cellX }
        assertCellAndSpan(widgetSlots[0].cellAndSpan, CellAndSpan(0, 0, 2, 2))
        assertCellAndSpan(widgetSlots[1].cellAndSpan, CellAndSpan(2, 2, 2, 2))

        val appSlots = balancedTemplate.items.filter { it.itemTypeId == ITEM_TYPE_APPLICATION }
        assertThat(appSlots).hasSize(6)

        val sortedAppSlots = appSlots.sortedBy { it.rank }
        assertCellAndSpan(sortedAppSlots[0].cellAndSpan, CellAndSpan(3, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[1].cellAndSpan, CellAndSpan(2, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[2].cellAndSpan, CellAndSpan(1, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[3].cellAndSpan, CellAndSpan(0, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[4].cellAndSpan, CellAndSpan(1, 3, 1, 1))
        assertCellAndSpan(sortedAppSlots[5].cellAndSpan, CellAndSpan(0, 3, 1, 1))
    }

    @Test
    fun generateTemplates_balanced_twoWidgets_alternate() = runBlocking {
        mockRandomDecision(false)
        val params = createParams(widgets = listOf(2 to 2, 2 to 2), appsCount = 6)
        val templates = generator.generateTemplates(params)

        // Expect 2 templates: Minimalist and
        // de-duplicated 2-widget layout
        assertThat(templates).hasSize(2)

        val balancedTemplate = templates.find { template ->
            template.items.count { it.itemTypeId == ITEM_TYPE_APPWIDGET } == 2
        }
        assertThat(balancedTemplate).isNotNull()

        val widgetSlots = balancedTemplate!!.items
            .filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
            .sortedBy { it.cellAndSpan.cellX }
        assertCellAndSpan(widgetSlots[0].cellAndSpan, CellAndSpan(0, 2, 2, 2))
        assertCellAndSpan(widgetSlots[1].cellAndSpan, CellAndSpan(2, 0, 2, 2))

        val appSlots = balancedTemplate.items.filter { it.itemTypeId == ITEM_TYPE_APPLICATION }
        assertThat(appSlots).hasSize(6)

        val sortedAppSlots = appSlots.sortedBy { it.rank }
        assertCellAndSpan(sortedAppSlots[0].cellAndSpan, CellAndSpan(3, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[1].cellAndSpan, CellAndSpan(2, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[2].cellAndSpan, CellAndSpan(1, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[3].cellAndSpan, CellAndSpan(0, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[4].cellAndSpan, CellAndSpan(3, 3, 1, 1))
        assertCellAndSpan(sortedAppSlots[5].cellAndSpan, CellAndSpan(2, 3, 1, 1))
    }

    @Test
    fun generateTemplates_maximalist_one4x2Widget() = runBlocking {
        val params = createParams(widgets = listOf(4 to 2), appsCount = 8)
        val templates = generator.generateTemplates(params)

        val maximalistTemplate = templates.find { template ->
            template.items.any {
                it.itemTypeId == ITEM_TYPE_APPWIDGET && it.cellAndSpan.spanX == 4
            }
        }
        assertThat(maximalistTemplate).isNotNull()

        val widgetSlot = maximalistTemplate!!.items
            .find { it.itemTypeId == ITEM_TYPE_APPWIDGET }!!
        assertCellAndSpan(widgetSlot.cellAndSpan, CellAndSpan(0, 1, 4, 2))

        val appSlots = maximalistTemplate.items.filter { it.itemTypeId == ITEM_TYPE_APPLICATION }
        assertThat(appSlots).hasSize(8)

        val sortedAppSlots = appSlots.sortedBy { it.rank }
        assertCellAndSpan(sortedAppSlots[0].cellAndSpan, CellAndSpan(3, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[7].cellAndSpan, CellAndSpan(0, 3, 1, 1))
    }

    @Test
    fun generateTemplates_maximalist_one2x2_one4x2_standard() = runBlocking {
        mockRandomDecision(true)
        val params = createParams(widgets = listOf(2 to 2, 4 to 2), appsCount = 4)
        val templates = generator.generateTemplates(params)

        val maximalistTemplate = templates.find { template ->
            val widgets = template.items
                .filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
            widgets.size == 2 && widgets.any { it.cellAndSpan.spanX == 4 }
        }
        assertThat(maximalistTemplate).isNotNull()

        val widgets = maximalistTemplate!!.items
            .filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
        val widget2x2 = widgets.find { it.cellAndSpan.spanX == 2 }!!
        val widget4x2 = widgets.find { it.cellAndSpan.spanX == 4 }!!

        assertCellAndSpan(widget2x2.cellAndSpan, CellAndSpan(0, 0, 2, 2))
        assertCellAndSpan(widget4x2.cellAndSpan, CellAndSpan(0, 2, 4, 2))

        val appSlots = maximalistTemplate.items.filter { it.itemTypeId == ITEM_TYPE_APPLICATION }
        assertThat(appSlots).hasSize(4)

        val sortedAppSlots = appSlots.sortedBy { it.rank }
        assertCellAndSpan(sortedAppSlots[0].cellAndSpan, CellAndSpan(3, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[3].cellAndSpan, CellAndSpan(0, 4, 1, 1))
    }

    @Test
    fun generateTemplates_maximalist_one2x2_one4x2_alternate() = runBlocking {
        mockRandomDecision(false)
        val params = createParams(widgets = listOf(2 to 2, 4 to 2), appsCount = 4)
        val templates = generator.generateTemplates(params)

        val maximalistTemplate = templates.find { template ->
            val widgets = template.items
                .filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
            widgets.size == 2 && widgets.any { it.cellAndSpan.spanX == 4 }
        }
        assertThat(maximalistTemplate).isNotNull()

        val widgets = maximalistTemplate!!.items
            .filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
        val widget2x2 = widgets.find { it.cellAndSpan.spanX == 2 }!!
        val widget4x2 = widgets.find { it.cellAndSpan.spanX == 4 }!!

        assertCellAndSpan(widget2x2.cellAndSpan, CellAndSpan(2, 0, 2, 2))
        assertCellAndSpan(widget4x2.cellAndSpan, CellAndSpan(0, 2, 4, 2))

        val appSlots = maximalistTemplate.items.filter { it.itemTypeId == ITEM_TYPE_APPLICATION }
        assertThat(appSlots).hasSize(4)

        val sortedAppSlots = appSlots.sortedBy { it.rank }
        assertCellAndSpan(sortedAppSlots[0].cellAndSpan, CellAndSpan(3, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[3].cellAndSpan, CellAndSpan(0, 4, 1, 1))
    }

    @Test
    fun generateTemplates_maximalist_threeWidgets_standard() = runBlocking {
        mockRandomDecision(true)
        val params = createParams(widgets = listOf(2 to 2, 2 to 2, 4 to 2), appsCount = 4)
        val templates = generator.generateTemplates(params)

        val maximalistTemplate = templates.find { template ->
            val widgets = template.items
                .filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
            widgets.size == 3
        }
        assertThat(maximalistTemplate).isNotNull()

        val widgetSlots = maximalistTemplate!!.items
            .filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
        val widgets2x2 = widgetSlots
            .filter { it.cellAndSpan.spanX == 2 }
            .sortedBy { it.cellAndSpan.cellX }
        val widget4x2 = widgetSlots.find { it.cellAndSpan.spanX == 4 }!!

        assertCellAndSpan(widgets2x2[0].cellAndSpan, CellAndSpan(0, 0, 2, 2))
        assertCellAndSpan(widgets2x2[1].cellAndSpan, CellAndSpan(2, 0, 2, 2))
        assertCellAndSpan(widget4x2.cellAndSpan, CellAndSpan(0, 2, 4, 2))

        val appSlots = maximalistTemplate.items.filter { it.itemTypeId == ITEM_TYPE_APPLICATION }
        assertThat(appSlots).hasSize(4)

        val sortedAppSlots = appSlots.sortedBy { it.rank }
        assertCellAndSpan(sortedAppSlots[0].cellAndSpan, CellAndSpan(3, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[1].cellAndSpan, CellAndSpan(2, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[2].cellAndSpan, CellAndSpan(1, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[3].cellAndSpan, CellAndSpan(0, 4, 1, 1))
    }

    @Test
    fun generateTemplates_maximalist_threeWidgets_alternate() = runBlocking {
        mockRandomDecision(false)
        val params = createParams(widgets = listOf(2 to 2, 2 to 2, 4 to 2), appsCount = 4)
        val templates = generator.generateTemplates(params)

        val maximalistTemplate = templates.find { template ->
            val widgets = template.items
                .filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
            widgets.size == 3
        }
        assertThat(maximalistTemplate).isNotNull()

        val widgetSlots = maximalistTemplate!!.items
            .filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
        val widgets2x2 = widgetSlots
            .filter { it.cellAndSpan.spanX == 2 }
            .sortedBy { it.cellAndSpan.cellX }
        val widget4x2 = widgetSlots.find { it.cellAndSpan.spanX == 4 }!!

        assertCellAndSpan(widget4x2.cellAndSpan, CellAndSpan(0, 0, 4, 2))
        assertCellAndSpan(widgets2x2[0].cellAndSpan, CellAndSpan(0, 2, 2, 2))
        assertCellAndSpan(widgets2x2[1].cellAndSpan, CellAndSpan(2, 2, 2, 2))

        val appSlots = maximalistTemplate.items.filter { it.itemTypeId == ITEM_TYPE_APPLICATION }
        assertThat(appSlots).hasSize(4)

        val sortedAppSlots = appSlots.sortedBy { it.rank }
        assertCellAndSpan(sortedAppSlots[0].cellAndSpan, CellAndSpan(3, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[1].cellAndSpan, CellAndSpan(2, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[2].cellAndSpan, CellAndSpan(1, 4, 1, 1))
        assertCellAndSpan(sortedAppSlots[3].cellAndSpan, CellAndSpan(0, 4, 1, 1))
    }

    @Test
    fun generateTemplates_orderOfTemplates() = runBlocking {
        val params = createParams(widgets = listOf(2 to 2, 2 to 2, 4 to 2), appsCount = 8)
        val templates = generator.generateTemplates(params)
        assertThat(templates).hasSize(3)

        val firstTemplate = templates[0]
        val secondTemplate = templates[1]
        val thirdTemplate = templates[2]

        assertThat(
            firstTemplate.items.count { it.itemTypeId == ITEM_TYPE_APPWIDGET }
        ).isEqualTo(0)

        val secondTemplateWidgets = secondTemplate.items
            .filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
        assertThat(secondTemplateWidgets).hasSize(2)
        assertThat(secondTemplateWidgets.all {
            it.cellAndSpan.spanX == 2 && it.cellAndSpan.spanY == 2
        }).isTrue()

        val thirdTemplateWidgets = thirdTemplate.items
            .filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
        assertThat(thirdTemplateWidgets).hasSize(3)
        assertThat(thirdTemplateWidgets.count { it.cellAndSpan.spanX == 2 }).isEqualTo(2)
        assertThat(thirdTemplateWidgets.count { it.cellAndSpan.spanX == 4 }).isEqualTo(1)
    }

    @Test
    fun generateTemplates_3x3Grid_degradesBalancedTo1Widget() = runBlocking {
        val params = createParams(
            widgets = listOf(2 to 2, 2 to 2),
            appsCount = 6,
            gridSize = Point(3, 3)
        )
        val templates = generator.generateTemplates(params)
        assertThat(templates).hasSize(2) // Minimalist and Balanced (Maximalist is duplicate)

        val balancedTemplate = templates.find { template ->
            template.items.count { it.itemTypeId == ITEM_TYPE_APPWIDGET } > 0
        }
        assertThat(balancedTemplate).isNotNull()
        val widgets = balancedTemplate!!.items.filter { it.itemTypeId == ITEM_TYPE_APPWIDGET }
        assertThat(widgets).hasSize(1)
        assertCellAndSpan(widgets[0].cellAndSpan, CellAndSpan(1, 0, 2, 2))
    }

    @Test
    fun generateTemplates_3x3Grid_degradesMaximalistTo1Widget() = runBlocking {
        val params = createParams(
            widgets = listOf(2 to 2, 2 to 2, 4 to 2),
            appsCount = 6,
            gridSize = Point(3, 3)
        )
        val templates = generator.generateTemplates(params)
        // Minimalist and one widget template (Balanced/Maximalist merged)
        assertThat(templates).hasSize(2)
    }

    @Test
    fun generateTemplates_3x3Grid_noMaximalistIfOnly4x2Widget() = runBlocking {
        val params = createParams(
            widgets = listOf(4 to 2),
            appsCount = 6,
            gridSize = Point(3, 3)
        )
        val templates = generator.generateTemplates(params)
        assertThat(templates).hasSize(1) // Only Minimalist
        val hasWidget = templates[0].items.any { it.itemTypeId == ITEM_TYPE_APPWIDGET }
        assertThat(hasWidget).isFalse()
    }

    @Test
    fun generateTemplates_4x3Grid_With4x2Widget() = runBlocking {
        val params = createParams(
            widgets = listOf(4 to 2),
            appsCount = 6,
            gridSize = Point(4, 3)
        )
        val templates = generator.generateTemplates(params)
        assertThat(templates).hasSize(2) // Minimalist and Maximalist
        val maximalist = templates.find { template ->
            template.items.any { it.itemTypeId == ITEM_TYPE_APPWIDGET }
        }
        assertThat(maximalist).isNotNull()
        val widget = maximalist!!.items.find { it.itemTypeId == ITEM_TYPE_APPWIDGET }!!
        assertCellAndSpan(widget.cellAndSpan, CellAndSpan(0, 1, 4, 2))
    }

    @Test
    fun generateTemplates_4x2Grid_noMaximalistIfOnly4x2Widget() = runBlocking {
        val params = createParams(
            widgets = listOf(4 to 2),
            appsCount = 6,
            gridSize = Point(4, 2)
        )
        val templates = generator.generateTemplates(params)
        assertThat(templates).hasSize(1) // Only Minimalist
        val hasWidget = templates[0].items.any { it.itemTypeId == ITEM_TYPE_APPWIDGET }
        assertThat(hasWidget).isFalse()
    }
}
