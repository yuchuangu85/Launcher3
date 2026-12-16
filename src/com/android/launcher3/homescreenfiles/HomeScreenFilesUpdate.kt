/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.launcher3.homescreenfiles

import android.net.Uri
import android.os.CancellationSignal
import android.os.UserHandle
import com.android.launcher3.Workspace
import com.android.launcher3.model.WorkspaceItemSpaceFinder
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemCoordinates
import java.util.concurrent.CompletableFuture

/** Represents an update to file items shown on the home screen. */
data class HomeScreenFilesUpdate
private constructor(
    val filesByUri: CompletableFuture<Map<Uri, HomeScreenFile?>>,
    val user: UserHandle,
    val extras: Extras,
    val type: Type,
    val cancellationSignal: CancellationSignal? = null,
) {
    /** Represents the type of update. */
    enum class Type {
        /** See [createDelayedInit]. */
        DELAYED_INIT,
        /** See [createIncrementalUpdate]. */
        INCREMENTAL_UPDATE,
        /** See [createPlaceholderUpdate]. */
        PLACEHOLDER_UPDATE,
    }

    /** Returns whether this is a delayed initialization. */
    val isDelayedInit: Boolean
        get() = type == Type.DELAYED_INIT

    /** Returns whether this is an incremental update. */
    val isIncrementalUpdate: Boolean
        get() = type == Type.INCREMENTAL_UPDATE

    /** Returns whether this is a placeholder update. */
    val isPlaceholderUpdate: Boolean
        get() = type == Type.PLACEHOLDER_UPDATE

    companion object {
        /**
         * Creates an update for a delayed initialization of all items shown on the home screen.
         *
         * Any files absent from the update will be removed from the workspace. Additionally, any
         * file items which have already been initialized are ignored.
         *
         * @param filesByUri The collection of file items that were updated.
         * @param user The user for which file items were updated.
         */
        @JvmStatic
        fun createDelayedInit(
            filesByUri: CompletableFuture<Map<Uri, HomeScreenFile?>>,
            user: UserHandle,
        ) =
            HomeScreenFilesUpdate(
                extras = Extras.Default,
                filesByUri = filesByUri,
                type = Type.DELAYED_INIT,
                user = user,
            )

        /**
         * Creates an update for a single item shown on the home screen.
         *
         * @param uri The URI of the file item that was updated.
         * @param file The file item that was updated.
         * @param user The user for which a file item was updated.
         * @param extras Used to apply special behaviors/properties when updating the model.
         * @param cancellationSignal Used to cancel the update on a best effort basis.
         */
        @JvmStatic
        fun createIncrementalUpdate(
            uri: Uri,
            file: CompletableFuture<HomeScreenFile?>,
            user: UserHandle,
            extras: Extras,
            cancellationSignal: CancellationSignal?,
        ) =
            HomeScreenFilesUpdate(
                extras = extras,
                filesByUri = file.thenApply { mapOf(uri to it) },
                type = Type.INCREMENTAL_UPDATE,
                user = user,
                cancellationSignal = cancellationSignal,
            )

        /**
         * Creates an update for a single item placeholder shown on the home screen.
         *
         * @param uri The URI of the file item placeholder that was updated.
         * @param file The file item placeholder that was updated.
         * @param user The user for which a file item placeholder was updated.
         * @param extras Used to apply special behaviors/properties when updating the model.
         */
        @JvmStatic
        fun createPlaceholderUpdate(
            uri: Uri,
            file: HomeScreenFile?,
            user: UserHandle,
            extras: Extras,
        ) =
            HomeScreenFilesUpdate(
                extras = extras,
                filesByUri = CompletableFuture.completedFuture(mapOf(uri to file)),
                type = Type.PLACEHOLDER_UPDATE,
                user = user,
            )
    }

    /**
     * Used to apply special behaviors/properties when updating the launcher model.
     *
     * @param createPlaceholder Whether to create a placeholder during copy/move operations.
     * @param findSpaceStartingFrom Coords passed to [WorkspaceItemSpaceFinder] when adding items.
     * @param placeholderItemId Identifier for a placeholder item to update when updating items.
     */
    data class Extras(
        val createPlaceholder: Boolean,
        val findSpaceStartingFrom: WorkspaceItemCoordinates,
        val placeholderItemId: Int,
    ) {
        companion object {
            @JvmStatic val Default by lazy { builder().build() }

            @JvmStatic fun builder() = Builder()
        }

        // NOTE: We support the builder pattern because [Extras] are predominantly created from Java
        // which does not benefit from kotlin's support for default arguments. Using @JvmOverloads
        // would be onerous as the number of possible extras continues to grow.
        class Builder {
            private var createPlaceholder = false
            private var findSpaceStartingFrom = WorkspaceItemCoordinates(Workspace.FIRST_SCREEN_ID)
            private var placeholderItemId = ItemInfo.NO_ID

            fun build() = Extras(createPlaceholder, findSpaceStartingFrom, placeholderItemId)

            fun createPlaceholder(value: Boolean) = apply { createPlaceholder = value }

            fun findSpaceStartingFrom(value: ItemInfo) =
                findSpaceStartingFrom(
                    WorkspaceItemCoordinates(
                        cellX = value.cellX,
                        cellY = value.cellY,
                        container = value.container,
                        screenId = value.screenId,
                    )
                )

            fun findSpaceStartingFrom(value: WorkspaceItemCoordinates) = apply {
                findSpaceStartingFrom = value
            }

            fun placeholderItemId(value: Int) = apply { placeholderItemId = value }
        }
    }
}
