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

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.util.window.WindowManagerProxy
import com.android.quickstep.util.SystemWindowManagerProxy
import javax.inject.Inject
import org.mockito.kotlin.argThat
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever

/** Factory for WindowManagerProxy for on-device tests */
class SandboxWmProxyFactory
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val actualProxy: SystemWindowManagerProxy,
) {

    fun getProxy(): WindowManagerProxy {
        // When overview on CD is enabled, DisplayController queries getInfoForDisplay instead of
        // getInfo for the primary (virtual) display used in tests. So, override it to get info from
        // the default display.
        val primaryDisplayId = context.displayId
        val primaryDisplay = actualProxy.getDisplay(ApplicationProvider.getApplicationContext())
        return spy(actualProxy) { mock ->
            doReturn(primaryDisplay)
                .whenever(mock)
                .getDisplay(argThat { context: Context -> context.displayId == primaryDisplayId })
        }
    }
}
