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

package com.android.launcher3.deviceprofile

import android.content.Context
import com.android.launcher3.DeviceProfile
import com.android.launcher3.deviceprofile.TaskbarProfile.Factory.createTaskbarProfile

object TaskbarDeviceProfileFactory {
    fun createDeviceProfile(
        originDeviceProfile: DeviceProfile,
        context: Context,
        isTransient: Boolean,
    ): DeviceProfile {
        val builder = originDeviceProfile.toBuilder()
        val copiedInstance = builder.build()

        val workspaceProfile =
            copiedInstance.workspaceProfile.copy(
                iconSizePx = copiedInstance.taskbarProfile.iconSize
            )
        return copiedInstance.copy(
            hotseatProfile =
                copiedInstance.hotseatProfile.copy(
                    // Taskbar should match the number of icons of hotseat
                    numShownIcons = originDeviceProfile.hotseatProfile.numShownIcons,
                    // Same QSB width to have a smooth animation
                    qsbWidth = originDeviceProfile.hotseatProfile.qsbWidth,
                ),
            workspaceProfile = workspaceProfile,
            taskbarProfile =
                createTaskbarProfile(
                    context.resources,
                    isTransient,
                    copiedInstance.deviceProperties.taskbarConfiguration.isTaskbarPresent,
                    copiedInstance.displayOptionSpec,
                ),
            folderProfile = builder.createFolderProfile(context.resources, workspaceProfile),
        )
    }
}
