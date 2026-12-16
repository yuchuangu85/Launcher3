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
import org.junit.rules.TestRule
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.stubbing.Answer

object RoboApiWrapper {

    private val impl: RoboApi by lazy {
        Class.forName("com.android.launcher3.util.RoboApiImpl").newInstance() as RoboApi
    }

    fun waitForLooperSync(looper: Looper) = impl.waitForLooperSync(looper)

    fun yieldToMainLooper() = impl.yieldToMainLooper()

    /** Rule to grant shortcuts permission */
    fun grantShortcutsPermissionRule(): TestRule = impl.grantShortcutsPermissionRule()

    /** Rule to grant widget bind permission */
    fun grantWidgetBindPermissionRule(): TestRule = impl.grantWidgetBindPermissionRule()

    /** Rule to screen record the device */
    fun screenRecordRule(): TestRule = impl.screenRecordRule()

    /** Converts the object into spy */
    @JvmOverloads
    fun Any.convertToSpy(
        stubOnly: Boolean = false,
        defaultAnswer: Answer<Any> = CALLS_REAL_METHODS,
    ) = impl.convertToSpy(this, stubOnly, defaultAnswer)

    /** The actual implementation is provided by the at build time by a sub-module */
    interface RoboApi {

        fun waitForLooperSync(looper: Looper)

        fun yieldToMainLooper()

        /** Rule to grant shortcuts permission */
        fun grantShortcutsPermissionRule(): TestRule

        /** Rule to grant widget bind permission */
        fun grantWidgetBindPermissionRule(): TestRule

        /** Rule to screen record the device */
        fun screenRecordRule(): TestRule

        /** Converts the object into spy */
        fun convertToSpy(target: Any, stubOnly: Boolean, defaultAnswer: Answer<Any>)
    }
}
