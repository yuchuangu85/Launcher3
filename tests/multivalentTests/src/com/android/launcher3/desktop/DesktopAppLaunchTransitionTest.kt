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

package com.android.launcher3.desktop

import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.SurfaceControl
import android.view.WindowManager.TRANSIT_OPEN
import android.window.TransitionInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.window.flags.Flags
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock

@SmallTest
@RunWith(AndroidJUnit4::class)
class DesktopAppLaunchTransitionTest {

    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()

    @Test
    @EnableFlags(Flags.FLAG_INACTIVE_DESKTOP_REPARENT_TRANSITION_FIX)
    fun getRootLeash_returnsTargetDisplayRootLeash() {
        val root0Leash = mock<SurfaceControl>()
        val root10Leash = mock<SurfaceControl>()

        val info = TransitionInfo(TRANSIT_OPEN, 0)
        info.addRoot(TransitionInfo.Root(0, root0Leash, 0, 0))
        info.addRoot(TransitionInfo.Root(10, root10Leash, 0, 0))

        val change =
            TransitionInfo.Change(null, mock()).apply {
                setDisplayId(/* start= */ 0, /* end= */ 10)
            }

        val rootLeash = DesktopAppLaunchTransition.getRootLeash(info, change)

        assertThat(rootLeash).isEqualTo(root10Leash)
    }

    @Test
    @EnableFlags(Flags.FLAG_INACTIVE_DESKTOP_REPARENT_TRANSITION_FIX)
    fun getRootLeash_targetDisplayRootNotFound_fallsBackToDefaultRootLeash() {
        val root0Leash = mock<SurfaceControl>()

        val info = TransitionInfo(TRANSIT_OPEN, 0)
        info.addRoot(TransitionInfo.Root(0, root0Leash, 0, 0))

        val change =
            TransitionInfo.Change(null, mock()).apply {
                setDisplayId(/* start= */ 0, /* end= */ 10)
            }

        val rootLeash = DesktopAppLaunchTransition.getRootLeash(info, change)

        assertThat(rootLeash).isEqualTo(root0Leash)
    }
}
