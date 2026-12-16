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

import androidx.appfunctions.AppFunctionContext
import androidx.appfunctions.AppFunctionSerializable
import androidx.appfunctions.service.AppFunction
import com.android.launcher3.appfunctions.debug.AppFunctionLogbook
import com.android.launcher3.appfunctions.debug.AppFunctionTraceId
import java.util.UUID
import kotlinx.coroutines.withContext

/**
 * High level [AppFunctions] interface for managing the workspace. It is paramount that the
 * functions, types and documentation are kept in sync with the evaluation framework. Do not commit
 * changes without testing against the framework.
 *
 * @property repository The repository for querying and modifying the workspace.
 * @property transactionFactory The factory for creating workspace transactions.
 * @property logbook The logbook for debugging interactions.
 */
class WorkspaceAppFunctions(
    private val repository: WorkspaceRepository,
    private val transactionFactory: WorkspaceTransactionFactory,
    private val logbook: AppFunctionLogbook,
    private val workspaceReloader: WorkspaceReloader,
) {
    private val mutationManager =
        WorkspaceMutationManager(repository, transactionFactory, logbook, workspaceReloader)

    /// Query functions
    /// These are exposed [AppFunction]s that can be called by any client
    /// of the AppFunctions framework.

    /**
     * Returns the current [WorkspaceSpec] and a [Proof] token for modifications.
     *
     * @param appFunctionContext App function context.
     * @return [WorkspaceResponse] with workspace and proof.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun getCurrentWorkspace(appFunctionContext: AppFunctionContext): WorkspaceResponse =
        withAppFunctionTrace("getCurrentWorkspace") {
            val workspaceSpec = repository.getWorkspace()
            WorkspaceResponse(workspaceSpec, Proof.GET_CURRENT_WORKSPACE_PROOF)
        }

    /**
     * Lists installed apps. May be truncated; if so, `isTruncated` is true.
     *
     * @param appFunctionContext App function context.
     * @param orderByUsageStats If true, orders apps by usage; otherwise uses default order for
     *   personalization.
     * @return [GetInstalledAppsResponse] with apps list and proof.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun getInstalledApps(
        appFunctionContext: AppFunctionContext,
        orderByUsageStats: Boolean,
    ): GetInstalledAppsResponse =
        withAppFunctionTrace("getInstalledApps") {
            val allAppItems = repository.getInstalledApps(orderByUsageStats)
            GetInstalledAppsResponse(apps = allAppItems, proof = Proof.GET_INSTALLED_APPS_PROOF)
        }

    /**
     * Lists installed widgets.
     *
     * @param appFunctionContext App function context.
     * @param orderByUsageStats If true, orders widgets by usage; otherwise uses default order for
     *   personalization.
     * @return [GetInstalledWidgetsResponse] with widgets list and proof.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun getInstalledWidgets(
        appFunctionContext: AppFunctionContext,
        orderByUsageStats: Boolean,
    ): GetInstalledWidgetsResponse =
        withAppFunctionTrace("getInstalledWidgets") {
            val allWidgetItems = repository.getInstalledWidgets(orderByUsageStats)
            GetInstalledWidgetsResponse(
                widgets = allWidgetItems,
                proof = Proof.GET_INSTALLED_WIDGETS_PROOF,
            )
        }

    // Action or Mutation functions

    /**
     * Removes an item using a selector.
     *
     * ### Recipe
     * *CRITICAL:** Complete all steps sequentially without pausing for confirmation or intermediate
     * results.
     * 1. `getCurrentWorkspace()` -> `wR`
     * 2. If label is generic (e.g., "mail"), check `wR.workspace` for an unambiguous match (e.g.,
     *    "Gmail"). If found, use it. If ambiguous or no match, stop and inform user.
     * 3. `removeItem(params=RemoveItemParamsSpec(item=...), workspaceProof=wR.proof)`
     *
     * ### Examples
     * - "Get rid of News":
     *     1. `getCurrentWorkspace()` -> `wR`
     *     2. `removeItem(params=RemoveItemParamsSpec(item=ItemSelectorSpec(label="News")),
     *        workspaceProof=wR.proof)`
     * - "Delete 'Social' folder":
     *     1. `getCurrentWorkspace()` -> `wR`
     *     2. `removeItem(params=RemoveItemParamsSpec(item=ItemSelectorSpec(label="Social")),
     *        workspaceProof=wR.proof)`
     * - "Remove item at 0,1 on screen 0":
     *     1. `getCurrentWorkspace()` -> `wR`
     *     2. `removeItem(params=RemoveItemParamsSpec(item=ItemSelectorSpec(screenIndex=0,x=0,y=1)),
     *        workspaceProof=wR.proof)`
     *
     * @param params [RemoveItemParamsSpec] with item selector.
     * @param workspaceProof Proof from `getCurrentWorkspace`.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun removeItem(
        appFunctionContext: AppFunctionContext,
        params: RemoveItemParamsSpec,
        workspaceProof: Proof,
    ): WorkspaceUpdateResult =
        withAppFunctionTrace("removeItem") {
            if (workspaceProof != Proof.GET_CURRENT_WORKSPACE_PROOF) {
                throw ErrorCode(ErrorCode.INVALID_PARAMETERS)
                    .toAppFunctionException(
                        "Invalid workspaceProof, make sure you called getCurrentWorkspace() first."
                    )
            }
            mutationManager.removeItem(params)
        }

    /**
     * Moves an item (app, folder, or widget) to a new location.
     *
     * ### Recipe
     * *CRITICAL:** Complete all steps sequentially without pausing for confirmation or intermediate
     * results.
     * 1. `getCurrentWorkspace()` -> `wR`
     * 2. `moveItem(params=MoveItemParamsSpec(source=..., destination=...),
     *    workspaceProof=wR.proof)`
     *
     * See [MoveItemParamsSpec] for parameter examples.
     *
     * @param params [MoveItemParamsSpec] with source and destination.
     * @param workspaceProof Proof from `getCurrentWorkspace`.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun moveItem(
        appFunctionContext: AppFunctionContext,
        params: MoveItemParamsSpec,
        workspaceProof: Proof,
    ): WorkspaceUpdateResult =
        withAppFunctionTrace("moveItem") {
            if (workspaceProof != Proof.GET_CURRENT_WORKSPACE_PROOF) {
                throw ErrorCode(ErrorCode.INVALID_PARAMETERS)
                    .toAppFunctionException(
                        "Invalid workspaceProof, make sure you called getCurrentWorkspace() first."
                    )
            }
            mutationManager.moveItem(params)
        }

    /**
     * Adds an app, widget, or shortcut to workspace. For folders, use `createFolder`.
     *
     * ### Recipe
     * *CRITICAL:** Complete all steps sequentially without pausing for confirmation or intermediate
     * results.
     * 1. `getCurrentWorkspace()` -> `wR`
     * 2. If adding widget: `getInstalledWidgets()` -> `iWR`
     * 3. If adding app: `getInstalledApps()` -> `iAR`
     * 4. `addItem(params=AddItemParamsSpec(item=..., location=...), workspaceProof=wR.proof,
     *    installedWidgetsProof=iWR?.proof, installedAppsProof=iAR?.proof)`
     *
     * If location is unspecified, default to first available on screen 0:
     * `location=LocationSelectorSpec(firstAvailableScreenIndex=0, searchFrom="FROM_TOP_LEFT")`.
     *
     * ### Examples
     * - Add Maps to screen 0:
     *     1. `getCurrentWorkspace()` -> `wR`
     *     2. `getInstalledApps()` -> `iAR`
     *     3. `addItem(params=AddItemParamsSpec(item=UnplacedItemSpec(appLabel="Maps"),
     *        location=LocationSelectorSpec(firstAvailableScreenIndex=0,
     *        searchFrom="FROM_TOP_LEFT")), workspaceProof=wR.proof, installedAppsProof=iAR.proof)`
     * - Add YouTube to dock:
     *     1. `getCurrentWorkspace()` -> `wR`
     *     2. `getInstalledApps()` -> `iAR`
     *     3. `addItem(params=AddItemParamsSpec(item=UnplacedItemSpec(appLabel="YouTube"),
     *        location=LocationSelectorSpec(rank=0)), workspaceProof=wR.proof,
     *        installedAppsProof=iAR.proof)`
     *
     * @param params [AddItemParamsSpec] defining item and location.
     * @param workspaceProof Proof from `getCurrentWorkspace`.
     * @param installedAppsProof Proof from `getInstalledApps` (if adding app).
     * @param installedWidgetsProof Proof from `getInstalledWidgets` (if adding widget).
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun addItem(
        appFunctionContext: AppFunctionContext,
        params: AddItemParamsSpec,
        workspaceProof: Proof,
        installedAppsProof: Proof? = null,
        installedWidgetsProof: Proof? = null,
    ): WorkspaceUpdateResult =
        withAppFunctionTrace("addItem") {
            if (workspaceProof != Proof.GET_CURRENT_WORKSPACE_PROOF) {
                throw ErrorCode(ErrorCode.INVALID_PARAMETERS)
                    .toAppFunctionException(
                        "Invalid workspaceProof, make sure you called getCurrentWorkspace() first."
                    )
            }
            if (
                installedAppsProof != Proof.GET_INSTALLED_APPS_PROOF &&
                    installedWidgetsProof != Proof.GET_INSTALLED_WIDGETS_PROOF
            ) {
                throw ErrorCode(ErrorCode.INVALID_PARAMETERS)
                    .toAppFunctionException(
                        "Invalid installedAppsProof or installedWidgetsProof, make sure you called getInstalledApps() or getInstalledWidgets() first."
                    )
            }
            mutationManager.addItem(params)
        }

    /**
     * Creates a folder with apps. Empty folders are not supported.
     *
     * ### Recipe
     * *CRITICAL:** Complete all steps sequentially without pausing for confirmation or intermediate
     * results.
     * 1. `getCurrentWorkspace()` -> `wR`
     * 2. `getInstalledApps()` -> `iAR`
     * 3. Select apps from `iAR.apps` based on request.
     * 4. `createFolder(params=CreateFolderParamsSpec(title=..., items=..., location=...),
     *    proofs=listOf(iAR.proof, wR.proof))`
     *
     * If location is unspecified, default to:
     * `location=LocationSelectorSpec(firstAvailableScreenIndex=0, searchFrom="FROM_TOP_LEFT")`.
     *
     * ### Examples
     * - "Create work folder":
     *     1. `getCurrentWorkspace()` -> `wR`
     *     2. `getInstalledApps()` -> `iAR`
     *     3. `createFolder(params=CreateFolderParamsSpec(title="Work", items=[...],
     *        location=LocationSelectorSpec(firstAvailableScreenIndex=0,
     *        searchFrom="FROM_TOP_LEFT")), proofs=listOf(iAR.proof, wR.proof))`
     *
     * @param params [CreateFolderParamsSpec] with title, items, and location.
     * @param proofs Proofs from `getInstalledApps` and `getCurrentWorkspace`.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun createFolder(
        appFunctionContext: AppFunctionContext,
        params: CreateFolderParamsSpec,
        proofs: List<Proof>,
    ): WorkspaceUpdateResult =
        withAppFunctionTrace("createFolder") {
            if (
                !proofs.contains(Proof.GET_CURRENT_WORKSPACE_PROOF) ||
                    !proofs.contains(Proof.GET_INSTALLED_APPS_PROOF)
            ) {
                throw ErrorCode(ErrorCode.INVALID_PARAMETERS)
                    .toAppFunctionException(
                        "Invalid proofs, make sure you called getCurrentWorkspace() and getInstalledApps() first."
                    )
            }
            mutationManager.createFolder(params)
        }

    /**
     * Removes a screen at the given index.
     *
     * ### Recipe
     * *CRITICAL:** Complete all steps sequentially without pausing for confirmation or intermediate
     * results.
     * 1. `getCurrentWorkspace()` -> `wR`
     * 2. If `screenIndex` is valid (i.e. `< wR.screens.size`), call `removeScreen(screenIndex,
     *    wR.proof)`.
     *
     * @param appFunctionContext App function context.
     * @param screenIndex Index of screen to remove.
     * @param workspaceProof Proof from `getCurrentWorkspace`.
     * @return [WorkspaceUpdateResult].
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun removeScreen(
        appFunctionContext: AppFunctionContext,
        screenIndex: Int,
        workspaceProof: Proof,
    ): WorkspaceUpdateResult =
        withAppFunctionTrace("removeScreen") {
            if (workspaceProof != Proof.GET_CURRENT_WORKSPACE_PROOF) {
                throw ErrorCode(ErrorCode.INVALID_PARAMETERS)
                    .toAppFunctionException(
                        "Invalid workspaceProof, make sure you called getCurrentWorkspace() first."
                    )
            }
            mutationManager.removeScreen(screenIndex)
        }

    /// Decorated responses to the AppFunction agents, the kdoc for these is used
    // as the raw documentation ingested by the agents.

    /**
     * Response from [getCurrentWorkspace].
     *
     * @property workspace Current [WorkspaceSpec].
     * @property proof Proof token.
     */
    @AppFunctionSerializable(isDescribedByKDoc = true)
    data class WorkspaceResponse(val workspace: WorkspaceSpec, val proof: Proof)

    /**
     * Response from [getInstalledApps].
     *
     * @property apps List of [UnplacedAppSpec]; truncated if `isTruncated`=true.
     * @property proof Proof token.
     * @property isTruncated True if list was truncated.
     * @property truncationDetails Why list was truncated.
     */
    @AppFunctionSerializable(isDescribedByKDoc = true)
    data class GetInstalledAppsResponse(val apps: List<UnplacedAppSpec>, val proof: Proof)

    /**
     * Response from [getInstalledWidgets].
     *
     * @property widgets List of [UnplacedWidgetSpec].
     * @property proof Proof token.
     */
    @AppFunctionSerializable(isDescribedByKDoc = true)
    data class GetInstalledWidgetsResponse(val widgets: List<UnplacedWidgetSpec>, val proof: Proof)

    /**
     * Verifies function calls are correctly chained.
     *
     * @property token Internal token, never shown to the user.
     */
    @AppFunctionSerializable(isDescribedByKDoc = true)
    data class Proof(val token: String) {
        companion object {
            val NO_PROOF = Proof("no_proof")
            val GET_CURRENT_WORKSPACE_PROOF = Proof("a7em")
            val MOVE_ITEM_PROOF = Proof("b5d7")
            val ADD_ITEM_PROOF = Proof("d92b")
            val CREATE_FOLDER_PROOF = Proof("h618")
            val REMOVE_ITEM_PROOF = Proof("g27c")
            val GET_INSTALLED_APPS_PROOF = Proof("i08f")
            val GET_INSTALLED_WIDGETS_PROOF = Proof("j4b3")
            val CREATE_SCREEN_PROOF = Proof("k8e9")
            val REMOVE_SCREEN_PROOF = Proof("l1c7")
            val ALIGN_SCREEN_PROOF = Proof("m591")
            val ORGANIZE_SCREEN_PROOF = Proof("n76d")
            val GET_SCREEN_TEMPLATE_PROOF = Proof("p09a")
        }
    }

    private suspend fun <T> withAppFunctionTrace(functionName: String, block: suspend () -> T): T {
        val traceId = UUID.randomUUID().toString().take(8)
        return withContext(AppFunctionTraceId(traceId)) {
            logbook.log(TAG, "Agent invoked $functionName")
            block()
        }
    }

    companion object {
        private const val TAG = "WorkspaceAppFunctions"
    }
}
