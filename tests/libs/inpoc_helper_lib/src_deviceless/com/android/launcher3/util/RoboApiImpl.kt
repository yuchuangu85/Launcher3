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

package com.android.launcher3.util

import android.os.Looper
import com.android.launcher3.util.RoboApiWrapper.RoboApi
import org.junit.Assume
import org.junit.rules.TestRule
import org.mockito.stubbing.Answer
import org.robolectric.Shadows

class RoboApiImpl : RoboApi {

    override fun waitForLooperSync(looper: Looper) {
        Shadows.shadowOf(looper).runToEndOfTasks()
    }

    override fun yieldToMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    /** Rule to grant shortcuts permission. No-op when running on robolectric */
    override fun grantShortcutsPermissionRule(): TestRule = TestRule { statement, _ -> statement }

    /** Rule to grant widget bind permission. No-op when running on robolectric */
    override fun grantWidgetBindPermissionRule(): TestRule = TestRule { statement, _ -> statement }

    /** Rule to screen record the device. No-op when running on robolectric */
    override fun screenRecordRule(): TestRule = TestRule { statement, _ -> statement }

    override fun convertToSpy(target: Any, stubOnly: Boolean, defaultAnswer: Answer<Any>) {
        Assume.assumeTrue("convertObjectToSpy is not supported in device-less tests", false)
    }
}
