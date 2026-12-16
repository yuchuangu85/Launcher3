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

import android.os.Handler
import android.os.Looper
import com.android.dx.mockito.inline.InlineDexmakerMockMaker
import com.android.dx.mockito.inline.extended.ExtendedMockito.spyOn
import com.android.launcher3.util.RoboApiWrapper.RoboApi
import com.android.launcher3.util.rule.ScreenRecordRule
import com.android.launcher3.util.rule.ShellCommandRule
import java.util.concurrent.CompletableFuture
import org.junit.rules.TestRule
import org.mockito.Mockito
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.withSettings
import org.mockito.stubbing.Answer

class RoboApiImpl : RoboApi {

    override fun waitForLooperSync(looper: Looper) {
        CompletableFuture<Void>().apply { Handler(looper).post { complete(null) } }.get()
    }

    override fun yieldToMainLooper() {
        // Intentionally left empty as this is not needed on device.
        // Main looper continues running anyway without the need to yield.
    }

    /** Rule to grant shortcuts permission */
    override fun grantShortcutsPermissionRule(): TestRule = ShellCommandRule.setDefaultLauncher()

    /** Rule to grant widget bind permission */
    override fun grantWidgetBindPermissionRule(): TestRule = ShellCommandRule.grantWidgetBind()

    /** Rule to screen record the device */
    override fun screenRecordRule(): TestRule = ScreenRecordRule()

    /**
     * Converts the object into spy
     *
     * When [defaultAnswer] is provided, it reimplements ExtendedMockito.spyOn. An object might
     * already be in use while some methods are already being mocked, causing race condition during
     * setup. This makes the mocking mostly atomic.
     */
    override fun convertToSpy(target: Any, stubOnly: Boolean, defaultAnswer: Answer<Any>) {
        if (defaultAnswer == CALLS_REAL_METHODS && !stubOnly) {
            spyOn(target)
        } else {
            check(InlineDexmakerMockMaker.onSpyInProgressInstance.get() == null) {
                "Cannot set up spying on an existing object while setting up spying for another existing object"
            }
            InlineDexmakerMockMaker.onSpyInProgressInstance.set(target)
            try {
                Mockito.mock(
                    target.javaClass,
                    withSettings().spiedInstance(target).defaultAnswer(defaultAnswer).let {
                        if (stubOnly) it.stubOnly() else it
                    },
                )
            } finally {
                InlineDexmakerMockMaker.onSpyInProgressInstance.remove()
            }
        }
    }
}
