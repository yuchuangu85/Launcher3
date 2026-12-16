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
package com.android.launcher3.appfunctions.workspace

/** Utility to generate a git-like diff between two [WorkspaceSpec] states. */
object WorkspaceDiff {

    /**
     * Generates a diff string between [before] and [after] workspace states.
     *
     * @return A formatted diff string, or empty string if no changes.
     */
    fun diff(before: WorkspaceSpec, after: WorkspaceSpec): String {
        val sb = StringBuilder()

        // 1. Grid changes
        if (before.rows != after.rows || before.columns != after.columns) {
            sb.appendLine("Grid size changed:")
            sb.appendLine("- ${before.rows ?: "?"}x${before.columns ?: "?"}")
            sb.appendLine("+ ${after.rows ?: "?"}x${after.columns ?: "?"}")
        }

        // 2. Screen changes
        val maxScreens = maxOf(before.screens.size, after.screens.size)
        for (i in 0 until maxScreens) {
            val beforeScreen = before.screens.getOrNull(i)
            val afterScreen = after.screens.getOrNull(i)

            when {
                beforeScreen != null && afterScreen == null -> {
                    // Screen removed
                    sb.appendLine("- [Screen $i]")
                    beforeScreen.items.forEach { item ->
                        sb.appendLine("-   ${item.toDiffString()}")
                    }
                }
                beforeScreen == null && afterScreen != null -> {
                    // Screen added
                    sb.appendLine("+ [Screen $i]")
                    afterScreen.items.forEach { item ->
                        sb.appendLine("+   ${item.toDiffString()}")
                    }
                }
                beforeScreen != null && afterScreen != null -> {
                    // Screen exists in both, diff items
                    val screenDiff = diffItems(beforeScreen.items, afterScreen.items)
                    if (screenDiff.isNotEmpty()) {
                        sb.appendLine("  [Screen $i]")
                        sb.append(screenDiff)
                    }
                }
            }
        }

        // 3. Hotseat changes
        val hotseatDiff = diffHotseat(before.hotseat.items, after.hotseat.items)
        if (hotseatDiff.isNotEmpty()) {
            sb.appendLine("  [Hotseat]")
            sb.append(hotseatDiff)
        }

        return sb.toString().trimEnd()
    }

    private fun diffItems(before: List<WorkspaceItemSpec>, after: List<WorkspaceItemSpec>): String {
        val sb = StringBuilder()
        val beforeMap = before.associateBy { "${it.x},${it.y}" }
        val afterMap = after.associateBy { "${it.x},${it.y}" }

        val allCoords = (beforeMap.keys + afterMap.keys).sortedWith(compareBy({
            val parts = it.split(",")
            parts[1].toInt() // y
        }, {
            val parts = it.split(",")
            parts[0].toInt() // x
        }))

        for (coord in allCoords) {
            val beforeItem = beforeMap[coord]
            val afterItem = afterMap[coord]

            when {
                beforeItem != null && afterItem == null -> {
                    sb.appendLine("-   ${beforeItem.toDiffString()}")
                }
                beforeItem == null && afterItem != null -> {
                    sb.appendLine("+   ${afterItem.toDiffString()}")
                }
                beforeItem != null && afterItem != null -> {
                    if (beforeItem != afterItem) {
                        sb.appendLine("-   ${beforeItem.toDiffString()}")
                        sb.appendLine("+   ${afterItem.toDiffString()}")
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun diffHotseat(before: List<HotseatItemSpec>, after: List<HotseatItemSpec>): String {
        val sb = StringBuilder()
        val maxLen = maxOf(before.size, after.size)
        for (i in 0 until maxLen) {
            val beforeItem = before.getOrNull(i)
            val afterItem = after.getOrNull(i)

            when {
                beforeItem != null && afterItem == null -> {
                    sb.appendLine("-   [$i]: ${beforeItem.toDiffString()}")
                }
                beforeItem == null && afterItem != null -> {
                    sb.appendLine("+   [$i]: ${afterItem.toDiffString()}")
                }
                beforeItem != null && afterItem != null -> {
                    if (beforeItem != afterItem) {
                        sb.appendLine("-   [$i]: ${beforeItem.toDiffString()}")
                        sb.appendLine("+   [$i]: ${afterItem.toDiffString()}")
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun WorkspaceItemSpec.toDiffString(): String {
        val typeStr = when {
            packageName != null && className != null && spanX != null && spanY != null -> "Widget"
            title != null && items != null -> "Folder"
            shortcutId != null && packageName != null -> "Shortcut"
            packageName != null && className != null -> "App"
            else -> "Item"
        }

        val detailStr = when (typeStr) {
            "Widget" -> "\"${label ?: description ?: ""}\" ($packageName/$className) [${spanX}x${spanY}]"
            "Folder" -> "\"$title\" [${items?.joinToString { it.label ?: it.packageName } ?: ""}]"
            "Shortcut" -> "\"${label ?: shortLabel ?: ""}\" ($packageName) [ID:$shortcutId]"
            "App" -> "\"${label ?: ""}\" ($packageName/$className)"
            else -> "Unknown ($packageName)"
        }

        return "($x, $y): $typeStr $detailStr"
    }

    private fun HotseatItemSpec.toDiffString(): String {
        val typeStr = when {
            title != null && items != null -> "Folder"
            packageName != null && className != null -> "App"
            else -> "Item"
        }

        val detailStr = when (typeStr) {
            "Folder" -> "\"$title\" [${items?.joinToString { it.label ?: it.packageName } ?: ""}]"
            "App" -> "\"${label ?: ""}\" ($packageName/$className)"
            else -> "Unknown ($packageName)"
        }

        return "$typeStr $detailStr"
    }
}
