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

package com.android.launcher3.dagger

import android.content.Context
import com.android.app.displaylib.fakes.FakePerDisplayRepository
import com.android.launcher3.DeviceProfile
import com.android.launcher3.secondarydisplay.SecondaryDisplayDelegate
import com.android.launcher3.secondarydisplay.SecondaryDisplayQuickstepDelegateImpl
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.views.ActivityContext
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

@RunWith(LauncherMultivalentJUnit::class)
class ActivityContextModuleTest {

    private val perDisplayComponent: PerDisplayComponent = mock()
    private val quickstepDelegate: SecondaryDisplayQuickstepDelegateImpl = mock()

    @Test
    fun provideSecondaryDisplayDelegate_whenComponentPresent_returnsQuickstepDelegate() {
        val displayId = 1
        val perDisplayComponentRepo = FakePerDisplayRepository { perDisplayComponent }

        val result =
            ActivityContextModule.provideSecondaryDisplayDelegate(
                displayId,
                perDisplayComponentRepo,
                { quickstepDelegate },
            )

        assertThat(result).isEqualTo(quickstepDelegate)
    }

    @Test
    fun provideSecondaryDisplayDelegate_whenComponentNull_returnsBaseSecondaryDisplayDelegate() {
        val displayId = 2
        val perDisplayComponentRepo = FakePerDisplayRepository<PerDisplayComponent>()

        val result =
            ActivityContextModule.provideSecondaryDisplayDelegate(
                displayId,
                perDisplayComponentRepo,
                { quickstepDelegate },
            )

        assertThat(result.javaClass).isEqualTo(SecondaryDisplayDelegate::class.java)
    }

    @Test
    fun provideDisplayId_returnsActivityContextDisplayId() {
        val displayId = 5
        val context = mock<Context> { on { it.displayId } doReturn displayId }
        val activityContext = mock<ActivityContext> { on { asContext() } doReturn context }

        val result = ActivityContextModule.provideDisplayId(activityContext)

        assertThat(result).isEqualTo(displayId)
    }

    @Test
    fun provideDeviceProfile_returnsActivityContextDeviceProfile() {
        val deviceProfile: DeviceProfile = mock()
        val activityContext =
            mock<ActivityContext> { on { it.deviceProfile } doReturn deviceProfile }

        val result = ActivityContextModule.provideDeviceProfile(activityContext)

        assertThat(result).isEqualTo(deviceProfile)
    }
}
