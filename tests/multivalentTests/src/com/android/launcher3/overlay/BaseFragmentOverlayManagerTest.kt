/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.launcher3.overlay

import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.allapps.AllAppsStore
import com.android.launcher3.dagger.ActivityContextComponent
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.qsb.OSEManager
import com.android.launcher3.qsb.OSEManager.OSEInfo
import com.android.launcher3.util.AllModulesForTest
import com.android.launcher3.util.EventLogArray
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.MutableListenableRef
import com.android.launcher3.util.SandboxApplication
import dagger.BindsInstance
import dagger.Component
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class BaseFragmentOverlayManagerTest {

    @get:Rule val appContext = SandboxApplication()
    private val activityComponent: ActivityContextComponent = mock()
    private val appsStore: AllAppsStore = mock()
    private val oseManager: OSEManager = mock()
    private val eventLogArray = EventLogArray("test", 10)
    private val overlayHost: OverlayHost = mock()

    @Before
    fun setup() {
        whenever(overlayHost.activityComponent).thenReturn(activityComponent)
        whenever(activityComponent.appsStore).thenReturn(appsStore)
        whenever(overlayHost.asContext()).thenReturn(appContext)
        whenever(overlayHost.uiExecutor).thenReturn(MAIN_EXECUTOR)

        appContext.initDaggerComponent(
            DaggerBaseFragmentOverlayManagerTestComponent.builder().bindOseManager(oseManager)
        )
        whenever(oseManager.oseInfo).thenReturn(MutableListenableRef(dummyOseInfo()))
    }

    @Test
    fun onActivityDestroyed_unregisterListeners() {
        val underTest = BaseFragmentOverlayManager(overlayHost, false, eventLogArray)

        underTest.onActivityDestroyed()

        verify(appsStore).removeUpdateListener(underTest)
    }

    @Test
    fun onOseChanged_recreatesOverlay_whenOseInfoTargetIsDifferent() {
        val underTest = BaseFragmentOverlayManager(overlayHost, false, eventLogArray)
        underTest.onOseChanged(dummyOseInfo(pkg = "pkg1"))

        verify(overlayHost).recreateOverlay()
    }

    @Test
    fun onOseChanged_recreatesOverlay_whenOseInfoAppIsDifferent() {
        val underTest = BaseFragmentOverlayManager(overlayHost, false, eventLogArray)
        underTest.onOseChanged(dummyOseInfo(versionCode = 2))

        verify(overlayHost).recreateOverlay()
    }

    @Test
    fun onOseChanged_does_not_recreate_whenOseInfoIsSame() {
        val underTest = BaseFragmentOverlayManager(overlayHost, false, eventLogArray)
        underTest.onOseChanged(dummyOseInfo())

        verify(overlayHost, never()).recreateOverlay()
    }

    @Test
    fun onOseChanged_recreatesOverlay_whenOseChangedToDisabledApp() {
        val underTest = BaseFragmentOverlayManager(overlayHost, false, eventLogArray)
        setIsOseAppSuspended(false)
        clearInvocations(overlayHost)

        underTest.onOseChanged(dummyOseInfo(pkg = "pkg3"))

        verify(overlayHost).recreateOverlay()
    }

    @Test
    fun oseAppDisabled_recreateActivity() {
        val underTest = BaseFragmentOverlayManager(overlayHost, false, eventLogArray)
        setIsOseAppSuspended(true)

        underTest.onAppsUpdated()

        verify(overlayHost).recreateOverlay()
    }

    @Test
    fun minusOneApp_reEnabled_recreateActivity() {
        val underTest = BaseFragmentOverlayManager(overlayHost, true, eventLogArray)
        setIsOseAppSuspended(false)

        underTest.onAppsUpdated()

        verify(overlayHost).recreateOverlay()
    }

    private fun setIsOseAppSuspended(minusOneAppSuspended: Boolean) {
        val osePkg = oseManager.oseInfo.value.pkg

        val osePkgAppInfo =
            AppInfo().apply {
                componentName = ComponentName(osePkg!!, "mock")
                user = Process.myUserHandle()
                if (minusOneAppSuspended) {
                    runtimeStatusFlags = runtimeStatusFlags or AppInfo.FLAG_DISABLED_SUSPENDED
                }
            }

        val appInfo2 =
            AppInfo().apply {
                componentName = ComponentName("pkg2", "mock")
                user = Process.myUserHandle()
            }

        val appInfo3 =
            AppInfo().apply {
                componentName = ComponentName("pkg3", "mock")
                user = Process.myUserHandle()
                runtimeStatusFlags = runtimeStatusFlags or AppInfo.FLAG_DISABLED_SUSPENDED
            }

        whenever(appsStore.apps).thenReturn(arrayOf(osePkgAppInfo, appInfo2, appInfo3))
    }

    private fun dummyOseInfo(
        pkg: String = "com.google.android.googlequicksearchbox",
        versionCode: Long = 1,
    ) =
        OSEInfo(
            pkg = pkg,
            overlayTarget =
                ActivityInfo().apply {
                    packageName = pkg
                    name = "mock"
                    applicationInfo =
                        ApplicationInfo().apply {
                            packageName = pkg
                            longVersionCode = versionCode
                            sourceDir = "/apk/$pkg/$versionCode"
                        }
                },
        )
}

@LauncherAppSingleton
@Component(modules = [AllModulesForTest::class])
interface BaseFragmentOverlayManagerTestComponent : LauncherAppComponent {
    @Component.Builder
    interface Builder : LauncherAppComponent.Builder {
        @BindsInstance fun bindOseManager(oseManager: OSEManager): Builder

        override fun build(): BaseFragmentOverlayManagerTestComponent
    }
}
