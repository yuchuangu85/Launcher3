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

package com.android.launcher3.organizer.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.DeviceProfile
import com.android.launcher3.InvariantDeviceProfile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class DeviceProfileRepositoryTest {

    private lateinit var repository: DeviceProfileRepository
    private lateinit var context: Context
    private lateinit var idp: InvariantDeviceProfile
    private lateinit var deviceProfile: DeviceProfile

    @Before
    fun setUp() {
        idp = mock()
        deviceProfile = mock()
        whenever(idp.getDeviceProfile(any())).thenReturn(deviceProfile)
        repository = DeviceProfileRepository(idp)
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun update_withValidContext_updatesDeviceProfile() {
        repository.update(context)
        assertThat(repository.deviceProfile.value).isEqualTo(deviceProfile)
    }

    @Test
    fun update_multipleTimes_emitsLatestDeviceProfile() {
        // First update
        repository.update(context)
        assertThat(repository.deviceProfile.value).isEqualTo(deviceProfile)

        // Create a new mock profile to simulate a change
        val newDeviceProfile = mock<DeviceProfile>()
        whenever(idp.getDeviceProfile(any())).thenReturn(newDeviceProfile)

        // Second update
        repository.update(context)
        assertThat(repository.deviceProfile.value).isEqualTo(newDeviceProfile)
    }

    @Test
    fun update_emitsToActiveCollectors() = runTest {
        val emissions = mutableListOf<DeviceProfile?>()
        val collectJob =
            launch(UnconfinedTestDispatcher()) {
                repository.deviceProfile.collect { emissions.add(it) }
            }

        repository.update(context)

        assertThat(emissions).hasSize(2)
        assertThat(emissions[0]).isNull()
        assertThat(emissions[1]).isEqualTo(deviceProfile)

        collectJob.cancel()
    }
}
