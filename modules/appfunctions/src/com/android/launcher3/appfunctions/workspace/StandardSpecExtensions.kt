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

/**
 * A standard library of simple, common extensions for [WorkspaceFlatTypes].
 *
 * The goal of this file is to provide basic property checks and safe fallbacks without modifying
 * [WorkspaceFlatTypes] directly.
 *
 * **What Belongs Here:**
 * - Inferring types purely from internal spec fields (e.g., checking if an item is a widget based
 *   on its populated fields).
 * - Simple reusable logic shared across multiple, different data types with analogous fields (e.g.,
 *   checking spans between workspace items and unplaced items).
 * - Safe parameter fallbacks and structural data coercion (e.g., `span ?: 1`).
 *
 * **What Does NOT Belong Here:**
 * - Complex business logic, asynchronous work, or layered logic better suited for feature-specific
 *   layers (such as dedicated validator classes).
 */

// -------------------------------------------------------------------
// 1. Span Constraints
// -------------------------------------------------------------------

/** Returns the explicit spanX or defaults to 1 for standard single-cell items. */
val UnplacedItemSpec.safeSpanX: Int
    get() = spanX ?: 1

/** Returns the explicit spanY or defaults to 1 for standard single-cell items. */
val UnplacedItemSpec.safeSpanY: Int
    get() = spanY ?: 1

/** Returns the explicit spanX or defaults to 1 for standard single-cell items. */
val WorkspaceItemSpec.safeSpanX: Int
    get() = spanX ?: 1

/** Returns the explicit spanY or defaults to 1 for standard single-cell items. */
val WorkspaceItemSpec.safeSpanY: Int
    get() = spanY ?: 1

// -------------------------------------------------------------------
// 2. Item Structure Helpers
// -------------------------------------------------------------------

/** Returns true if the [UnplacedItemSpec] represents a folder. */
val UnplacedItemSpec.isFolder: Boolean
    get() = items != null

/** Returns true if the [UnplacedItemSpec] represents a shortcut. */
val UnplacedItemSpec.isShortcut: Boolean
    get() = shortcutId != null

/** Returns true if the [UnplacedItemSpec] represents a widget. */
val UnplacedItemSpec.isWidget: Boolean
    get() = spanX != null || spanY != null || description != null

/** Returns true if this item is allowed to be placed inside a folder. */
val UnplacedItemSpec.canBeInFolder: Boolean
    get() = !isWidget && !isFolder

/** Returns true if the [WorkspaceItemSpec] represents a widget. */
val WorkspaceItemSpec.isWidget: Boolean
    get() =
        packageName != null &&
            className != null &&
            (spanX != null || spanY != null || description != null)

/** Returns true if the [WorkspaceItemSpec] represents a folder. */
val WorkspaceItemSpec.isFolder: Boolean
    get() = items != null

/** Returns true if this item is allowed to be placed inside a folder. */
val WorkspaceItemSpec.canBeInFolder: Boolean
    get() = !isWidget && !isFolder

// -------------------------------------------------------------------
// 3. Flat Object Mapping
// -------------------------------------------------------------------

/** Converts a simple [HotseatItemSpec] mapping to [WorkspaceItemSpec]. */
fun HotseatItemSpec.toWorkspaceItemSpec(): WorkspaceItemSpec {
    return WorkspaceItemSpec(
        appLabel = this.appLabel,
        packageName = this.packageName,
        className = this.className,
        label = this.label,
        category = this.category,
        title = this.title,
        items = this.items,
        x = -1,
        y = -1,
    )
}
