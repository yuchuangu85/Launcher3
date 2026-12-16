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

package com.android.launcher3.backuprestore

import androidx.annotation.WorkerThread
import com.android.launcher3.model.ModelDbController
import com.android.launcher3.provider.IRestoreDbTaskWriteDao

interface RestoreAppWidgetIds {

    @WorkerThread
    fun restore(
        controller: ModelDbController,
        // TODO remove when flag enable_restoredbtask_modelwriter_refactor is cleaned up
        restoreDbTaskWriteDao: IRestoreDbTaskWriteDao,
    )
}
