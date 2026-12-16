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
package com.android.launcher3.provider

import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.android.launcher3.Flags
import com.android.launcher3.LauncherFiles
import com.android.launcher3.backuprestore.LauncherRestoreEventLogger
import com.android.launcher3.backuprestore.RestoreAppWidgetIds
import com.android.launcher3.celllayout.CellPosMapper
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.logging.FileLog
import com.android.launcher3.logging.KnownIssuesLogger
import com.android.launcher3.model.BgDataModel.ModificationSource.ModelTask
import com.android.launcher3.model.DeviceGridState
import com.android.launcher3.model.ModelDbController
import com.android.launcher3.model.ModelWriterFactory
import com.android.launcher3.model.scheduleTransactionSuspending
import com.android.launcher3.provider.LauncherDbUtils.SQLiteTransaction
import java.util.function.Consumer
import javax.inject.Inject
import kotlinx.coroutines.runBlocking

/**
 * Handles the restore task for Launcher3. It has the below responsibilities:
 * - Creating and executing the RestoreDbTask
 * - Creating empty DB if restore fails
 * - Cleaning up LauncherPrefs
 */
class RestoreDbTaskHandler
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val restoreStateManager: RestoreStateManager,
    private val modelWriterFactory: ModelWriterFactory,
    private val restoreAppWidgetIds: RestoreAppWidgetIds,
    private val restoreEventLogger: LauncherRestoreEventLogger,
    private val factory: RestoreDbTask.Factory,
) {

    fun create(): Consumer<ModelDbController> {
        if (!restoreStateManager.isPending()) {
            Log.d(TAG, "No restore task pending, exiting RestoreDbTask")
            return Consumer {}
        }

        // Perform any disk updates before accessing the actual database.
        val deviceGridState = DeviceGridState(context)
        FileLog.d(TAG, "restoreIfNeeded: deviceGridState from context: $deviceGridState")
        removeOldDBs(oldPhoneDbFileName = deviceGridState.dbFile)

        return Consumer { dbController: ModelDbController ->
            if (!performRestore(dbController)) {
                KnownIssuesLogger.logRestoreDbFallback(restoreEventLogger)
                dbController.createEmptyDB()
            }
            // Set is pending to false irrespective of the result, so that it doesn't get
            // executed again.
            restoreStateManager.removeRestoreFlagSync()
        }
    }

    private fun performRestore(controller: ModelDbController): Boolean {
        val db = controller.db

        FileLog.d(TAG, "performRestore: starting restore from db")
        try {
            if (Flags.enableRestoredbtaskModelwriterRefactor()) {
                FileLog.d(TAG, "performRestore: Using atomic path (IModelWriter)")
                val modelWriter =
                    modelWriterFactory.create(
                        verifyChanges = false,
                        cellPosMapper = CellPosMapper.DEFAULT,
                        modificationSource = ModelTask,
                        owner = null,
                    )

                runBlocking {
                    modelWriter.scheduleTransactionSuspending { transactionContext ->
                        val writeDao = RestoreDbTaskWriteDao(controller)
                        val transactionWriteDao =
                            RestoreDbTransactionContext(transactionContext, writeDao)
                        val task = factory.create(transactionWriteDao, controller)

                        task.sanitizeDB(db)
                        restoreAppWidgetIds.restore(controller, writeDao)
                    }
                }
                return true
            }

            FileLog.d(TAG, "performRestore: Using legacy path (SQLiteTransaction)")
            val writeDao = LegacyRestoreDbTaskWriteDao(db)
            SQLiteTransaction(db).use { t ->
                val task = factory.create(writeDao, controller)
                task.sanitizeDB(db)
                restoreAppWidgetIds.restore(controller, writeDao)
                t.commit()
                return true
            }
        } catch (e: Exception) {
            FileLog.e(TAG, "Failed to verify db", e)
            return false
        }
    }

    /** Only keep the last database used on the previous device. */
    @VisibleForTesting
    fun removeOldDBs(oldPhoneDbFileName: String) {
        // At this point idp.dbFile contains the name of the dbFile from the previous phone
        LauncherFiles.GRID_DB_FILES.stream()
            .filter { dbName: String -> dbName != oldPhoneDbFileName }
            .forEach { dbName: String ->
                if (context.deleteDatabase(dbName)) {
                    FileLog.d(TAG, "Removed old grid db file: $dbName")
                }
            }
    }

    companion object {

        // Keep it consistent with RestoreDbTask since it is commonly used filtering logcat
        private const val TAG = "RestoreDbTask"
    }
}
