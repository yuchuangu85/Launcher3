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

package com.android.launcher3.popup

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import android.widget.Toast.LENGTH_SHORT
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.logging.StatsLogManager.LauncherEvent
import com.android.launcher3.model.WellbeingModel
import com.android.launcher3.model.data.ItemInfo
import java.lang.ref.WeakReference
import javax.inject.Inject

private const val TAG = "WellbeingPopupSource"

class WellbeingPopupDataMapper
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val wellbeingModel: WellbeingModel,
) : PopupDataMapper {

    override fun getPopupDataByItemInfo(itemInfo: ItemInfo): List<PopupData>? {
        val pkg = itemInfo.targetPackage ?: return null
        val action = wellbeingModel.getActionForApp(pkg, itemInfo.user.identifier) ?: return null

        return listOf(
            PopupData(
                iconResId = R.drawable.hourglass_24px,
                labelResId = R.string.pause_app_label,
                category = PopupCategory.SYSTEM_SHORTCUT,
                type = "wellbeing",
                eventId = LauncherEvent.LAUNCHER_SYSTEM_SHORTCUT_PAUSE_TAP,
                popupAction = { target, _, _ ->
                    val weakTarget = WeakReference(target)
                    try {
                        action.actionIntent.send(
                            target.asContext(),
                            0,
                            Intent().putExtra(Intent.EXTRA_PACKAGE_NAME, pkg),
                            { _, _, _, resultData, _ ->
                                if (resultData != null && resultData.isNotEmpty()) {
                                    Log.e(
                                        TAG,
                                        "Remote action returned result: ${action.title}, $pkg : $resultData",
                                    )
                                    weakTarget.get()?.let { wt ->
                                        Toast.makeText(wt.asContext(), resultData, LENGTH_SHORT)
                                            .show()
                                    }
                                }
                            },
                            target.uiExecutor.handler,
                            null,
                            Utilities.allowBGLaunch(ActivityOptions.makeBasic()).toBundle(),
                        )
                    } catch (e: PendingIntent.CanceledException) {
                        Log.e(TAG, "Remote action canceled: ${action.title}, $pkg", e)
                        Toast.makeText(
                                target.asContext(),
                                context.getString(R.string.remote_action_failed, action.title),
                                LENGTH_SHORT,
                            )
                            .show()
                    }
                },
            )
        )
    }
}
