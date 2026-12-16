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
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FOLDER
import com.android.launcher3.util.CellAndSpan
import com.android.launcher3.organizer.domain.model.TemplateArchetype
import com.android.launcher3.organizer.domain.model.TemplateGenerationParams
import com.android.launcher3.organizer.domain.model.Template
import com.android.launcher3.organizer.domain.model.TemplateItem
import javax.inject.Inject
import kotlin.random.Random
import androidx.annotation.VisibleForTesting

/** Generate templates using a preset set of rules. */
class PresetTemplateGenerator @Inject constructor() : TemplateGenerator {

    @VisibleForTesting
    var random: Random = Random.Default

    override suspend fun generateTemplates(
        params: TemplateGenerationParams
    ): List<Template> {
        val gridSize = params.gridSize
        val n = params.n
        if (gridSize.x <= 0 || gridSize.y <= 0) return emptyList()

        val availableWidgets = params.availableWidgetSpans
        val num2x2 = availableWidgets.count { it.first == 2 && it.second == 2 }
        val num4x2 = availableWidgets.count { it.first == 4 && it.second == 2 }

        val templates = mutableListOf<Template>()

        val specs = listOf(minimalistSpec, balancedSpec, maximalistSpec)

        for (spec in specs) {
            if (spec.canShow(gridSize, params.availableAppCount, num2x2, num4x2)) {
                val widgetPlacements = spec.selectWidgets(num2x2, num4x2, gridSize, random)
                templates.add(
                    buildTemplate(
                        gridSize,
                        widgetPlacements,
                        params.availableAppCount,
                        spec.maxAppRows,
                        spec.archetype
                    )
                )
            }
        }

        // De-duplicate templates based on their items' properties.
        return templates.distinctBy { it.items }.take(n)
    }

    private fun isCovered(x: Int, y: Int, widgets: List<TemplateItem>): Boolean {
        for (widget in widgets) {
            val cell = widget.cellAndSpan
            if (x >= cell.cellX && x < cell.cellX + cell.spanX &&
                y >= cell.cellY && y < cell.cellY + cell.spanY) {
                return true
            }
        }
        return false
    }

    private fun buildTemplate(
        gridSize: Point,
        widgetSpecs: List<CellAndSpan>,
        availableAppCount: Int,
        maxAppRows: Int,
        archetype: TemplateArchetype,
    ): Template {
        val items = mutableListOf<TemplateItem>()

        val widgets = widgetSpecs.map { spec ->
            TemplateItem(spec, ITEM_TYPE_APPWIDGET)
        }
        items.addAll(widgets)

        var placedApps = 0
        val startY = gridSize.y - 1
        val endY = (gridSize.y - maxAppRows).coerceAtLeast(0)
        for (y in startY downTo endY) {
            for (x in gridSize.x - 1 downTo 0) {
                if (placedApps >= availableAppCount) break
                if (!isCovered(x, y, widgets)) {
                    val rank = placedApps + 1
                    items.add(
                        TemplateItem(
                            CellAndSpan(x, y, 1, 1),
                            ITEM_TYPE_APPLICATION,
                            rank = rank
                        )
                    )
                    placedApps++
                }
            }
        }

        return Template(items, archetype)
    }

    companion object {
        private val minimalistSpec = TemplateSpec(
            archetype = TemplateArchetype.MINIMALIST,
            maxAppRows = 1,
            canShow = { gridSize, availableAppCount, _, _ -> availableAppCount >= gridSize.x },
            selectWidgets = { _, _, _, _ -> emptyList() }
        )

        private val balancedSpec = TemplateSpec(
            archetype = TemplateArchetype.BALANCED,
            maxAppRows = 2,
            canShow = { gridSize, _, num2x2, _ ->
                num2x2 >= 1 && gridSize.x >= 2 && gridSize.y >= 2
            },
            selectWidgets = { num2x2, _, gridSize, random ->
                val canFitTwo = gridSize.x >= 2 && gridSize.y >= 4
                if (num2x2 >= 2 && canFitTwo) {
                    if (random.nextBoolean()) {
                        listOf(
                            CellAndSpan(0, 0, 2, 2),
                            CellAndSpan(gridSize.x - 2, 2, 2, 2)
                        )
                    } else {
                        listOf(
                            CellAndSpan(gridSize.x - 2, 0, 2, 2),
                            CellAndSpan(0, 2, 2, 2)
                        )
                    }
                } else {
                    listOf(CellAndSpan(gridSize.x - 2, 0, 2, 2))
                }
            }
        )

        private val maximalistSpec = TemplateSpec(
            archetype = TemplateArchetype.MAXIMALIST,
            maxAppRows = 2,
            canShow = { gridSize, _, num2x2, num4x2 ->
                (num2x2 >= 1 && gridSize.x >= 2 && gridSize.y >= 2) ||
                (num4x2 >= 1 && gridSize.x >= 4 && gridSize.y >= 3)
            },
            selectWidgets = { num2x2, num4x2, gridSize, random ->
                val fit4x2 = gridSize.x >= 4 && gridSize.y >= 3
                val fitOne2x2 = gridSize.x >= 2 && gridSize.y >= 2
                val fitTwo2x2 = gridSize.x >= 2 && gridSize.y >= 4
                val fit2x2And4x2 = gridSize.x >= 4 && gridSize.y >= 4

                val canPlaceThree = num4x2 >= 1 && num2x2 >= 2 && fit2x2And4x2
                val canPlaceTwoDifferent = num4x2 >= 1 && num2x2 >= 1 && fit2x2And4x2
                val canPlaceOnly4x2 = num4x2 >= 1 && fit4x2
                val canPlaceTwo2x2 = num2x2 >= 2 && fitTwo2x2
                val canPlaceOne2x2 = num2x2 >= 1 && fitOne2x2

                when {
                    canPlaceThree -> {
                        if (random.nextBoolean()) {
                            listOf(
                                CellAndSpan(0, 0, 2, 2),
                                CellAndSpan(2, 0, 2, 2),
                                CellAndSpan(0, 2, 4, 2)
                            )
                        } else {
                            listOf(
                                CellAndSpan(0, 0, 4, 2),
                                CellAndSpan(0, 2, 2, 2),
                                CellAndSpan(2, 2, 2, 2)
                            )
                        }
                    }
                    canPlaceTwoDifferent -> {
                        if (random.nextBoolean()) {
                            listOf(
                                CellAndSpan(0, 0, 2, 2),
                                CellAndSpan(0, 2, 4, 2)
                            )
                        } else {
                            listOf(
                                CellAndSpan(gridSize.x - 2, 0, 2, 2),
                                CellAndSpan(0, 2, 4, 2)
                            )
                        }
                    }
                    canPlaceOnly4x2 -> {
                        listOf(CellAndSpan(0, 1, 4, 2))
                    }
                    canPlaceTwo2x2 -> {
                        if (random.nextBoolean()) {
                            listOf(
                                CellAndSpan(0, 0, 2, 2),
                                CellAndSpan(gridSize.x - 2, 2, 2, 2)
                            )
                        } else {
                            listOf(
                                CellAndSpan(gridSize.x - 2, 0, 2, 2),
                                CellAndSpan(0, 2, 2, 2)
                            )
                        }
                    }
                    canPlaceOne2x2 -> {
                        listOf(CellAndSpan(gridSize.x - 2, 0, 2, 2))
                    }
                    else -> emptyList()
                }
            }
        )
    }
}

private data class TemplateSpec(
    val archetype: TemplateArchetype,
    val maxAppRows: Int,
    val canShow: (gridSize: Point, availableAppCount: Int, num2x2: Int, num4x2: Int) -> Boolean,
    val selectWidgets: (num2x2: Int, num4x2: Int, gridSize: Point, random: Random)
        -> List<CellAndSpan>
)



