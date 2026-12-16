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

package com.android.launcher3

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.DeviceProfile.OnDeviceProfileChangeListener
import com.android.launcher3.dagger.ActivityContextComponent
import com.android.launcher3.testcomponent.BaseTestingActivity
import com.android.launcher3.util.ViewCache
import com.android.launcher3.util.WeakCleanupSet
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.BaseDragLayer
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class ExtendedEditTextTest {

    private lateinit var scenario: ActivityScenario<BaseTestingActivity>
    private lateinit var activity: BaseTestingActivity
    private lateinit var extendedEditText: ExtendedEditText
    private lateinit var mockImm: InputMethodManager

    @Before
    fun setUp() {
        // Skip device-side execution of these tests as they require a dummy activity
        // (BaseTestingActivity) which fails with process mismatch on device.
        Assume.assumeTrue(Build.FINGERPRINT.contains("robolectric"))

        val context = InstrumentationRegistry.getInstrumentation().context
        val intent = Intent(context, BaseTestingActivity::class.java)
        scenario = ActivityScenario.launch(intent)
        scenario.onActivity { act ->
            activity = act
            mockImm = mock(InputMethodManager::class.java)

            val testContext = TestActivityContext(activity)
            extendedEditText = ExtendedEditText(testContext)
            extendedEditText.setMockInputMethodManager(mockImm)

            // Make it focusable to ensure requestFocus works
            extendedEditText.isFocusable = true
            extendedEditText.isFocusableInTouchMode = true

            // Attach it to window. This makes View.post work naturally!
            activity.setContentView(extendedEditText)
        }
    }

    @After
    fun tearDown() {
        if (::scenario.isInitialized) {
            scenario.close()
        }
    }

    @Test
    fun showKeyboard_immActive_showsImmediately() {
        // Arrange
        whenever(mockImm.isActive(extendedEditText)).thenReturn(true)

        // Establish connection first
        val mockIc = mock(InputConnection::class.java)
        runOnMain { extendedEditText.handleCreateInputConnection(mockIc) }

        // Act
        runOnMain { extendedEditText.showKeyboard() }

        // Assert
        verify(mockImm, times(1)).showSoftInput(extendedEditText, InputMethodManager.SHOW_IMPLICIT)
    }

    @Test
    fun showKeyboard_immNotActive_defersShow() {
        // Arrange: mHasActiveInputConnection is false initially

        // Act (run on main thread because showKeyboard touches UI/focus)
        runOnMain { extendedEditText.showKeyboard() }

        // Assert: should NOT show immediately
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())

        // Act: simulate system calling onCreateInputConnection (run on main thread)
        runOnMain { extendedEditText.onCreateInputConnection(EditorInfo()) }

        // Assert: should show after connection is created (posted to main looper)
        // Wait for the posted runnable to execute. Must be called on test thread.
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        verify(mockImm, times(1)).showSoftInput(extendedEditText, InputMethodManager.SHOW_IMPLICIT)
    }

    @Test
    fun showKeyboard_immNotActive_defersShow_dummyConnectionDoesNotShow() {
        // Act: request show keyboard (will be deferred)
        runOnMain { extendedEditText.showKeyboard() }

        // Assert: should NOT show immediately
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())

        // Act: call handleCreateInputConnection directly with dummy connection (null)
        runOnMain { extendedEditText.handleCreateInputConnection(null) }

        // Assert: should NOT show because the connection is dummy (null)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())

        // Arrange: prepare mock InputConnection
        val mockIc = mock(InputConnection::class.java)

        // Act: call handleCreateInputConnection again with real connection (non-null)
        runOnMain { extendedEditText.handleCreateInputConnection(mockIc) }

        // Assert: should show now
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        verify(mockImm, times(1)).showSoftInput(extendedEditText, InputMethodManager.SHOW_IMPLICIT)
    }

    @Test
    fun showKeyboard_immNotActive_cancelledOnFocusLoss_afterDummyConnection() {
        // Act: request show keyboard (will be deferred)
        runOnMain { extendedEditText.showKeyboard() }

        // Assert: should NOT show immediately
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())

        // Act: call handleCreateInputConnection directly with dummy connection (null)
        runOnMain { extendedEditText.handleCreateInputConnection(null) }

        // Act: lose focus after dummy connection is established
        runOnMain { extendedEditText.clearFocus() }

        // Arrange: prepare mock InputConnection
        val mockIc = mock(InputConnection::class.java)

        // Act: call handleCreateInputConnection again with real connection (should not show)
        runOnMain { extendedEditText.handleCreateInputConnection(mockIc) }

        // Assert: should NOT show because it was cancelled
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())
    }

    @Test
    fun showKeyboard_immNotActive_cancelledOnFocusLoss() {
        // Act: request show keyboard (will be deferred)
        runOnMain { extendedEditText.showKeyboard() }

        // Assert: should NOT show immediately
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())

        // Act: lose focus before connection is established
        runOnMain { extendedEditText.clearFocus() }

        // Act: simulate system calling onCreateInputConnection
        runOnMain { extendedEditText.onCreateInputConnection(EditorInfo()) }

        // Assert: should NOT show because it was cancelled on focus loss
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())
    }

    @Test
    fun showKeyboard_immNotActive_cancelledOnWindowFocusLoss() {
        // Act: request show keyboard (will be deferred)
        runOnMain { extendedEditText.showKeyboard() }

        // Assert: should NOT show immediately
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())

        // Act: lose window focus before connection is established
        runOnMain { extendedEditText.onWindowFocusChanged(false) }

        // Act: simulate system calling onCreateInputConnection
        runOnMain { extendedEditText.onCreateInputConnection(EditorInfo()) }

        // Assert: should NOT show because it was cancelled on window focus loss
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())
    }

    @Test
    fun showKeyboard_immNotActive_cancelledOnDetachedFromWindow() {
        // Act: request show keyboard (will be deferred)
        runOnMain { extendedEditText.showKeyboard() }

        // Assert: should NOT show immediately
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())

        // Act: detach from window before connection is established
        runOnMain {
            activity.setContentView(View(activity)) // Detaches extendedEditText
        }

        // Act: simulate system calling onCreateInputConnection
        runOnMain { extendedEditText.onCreateInputConnection(EditorInfo()) }

        // Assert: should NOT show because it was cancelled on detach
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())
    }

    @Test
    fun showKeyboard_immNotActive_cancelledOnVisibilityChanged() {
        // Act: request show keyboard (will be deferred)
        runOnMain { extendedEditText.showKeyboard() }

        // Assert: should NOT show immediately
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())

        // Act: change visibility to GONE before connection is established
        runOnMain { extendedEditText.visibility = View.GONE }

        // Act: simulate system calling onCreateInputConnection
        runOnMain { extendedEditText.onCreateInputConnection(EditorInfo()) }

        // Assert: should NOT show because it was cancelled on visibility change (via clearFocus)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())
    }

    @Test
    fun showKeyboard_immNotActive_cancelledOnHideKeyboardWithoutClearFocus() {
        // Act: request show keyboard (will be deferred)
        runOnMain { extendedEditText.showKeyboard() }

        // Assert: should NOT show immediately
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())

        // Act: hide keyboard without clearing focus
        runOnMain { extendedEditText.hideKeyboard(/* clearFocus= */ false) }

        // Act: simulate system calling onCreateInputConnection
        runOnMain { extendedEditText.onCreateInputConnection(EditorInfo()) }

        // Assert: should NOT show because it was cancelled on hideKeyboard
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())
    }

    @Test
    fun requestShowKeyboardForControlledAnimation_immActive_showsAfterPost() {
        // Arrange
        whenever(mockImm.isActive(extendedEditText)).thenReturn(true)

        // Establish connection first
        val mockIc = mock(InputConnection::class.java)
        runOnMain { extendedEditText.handleCreateInputConnection(mockIc) }

        // Act
        runOnMain { extendedEditText.requestShowKeyboardForControlledAnimation() }

        // Assert: should show after posted runnable executes
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        verify(mockImm, times(1)).showSoftInput(extendedEditText, InputMethodManager.SHOW_IMPLICIT)
    }

    @Test
    fun requestShowKeyboardForControlledAnimation_immNotActive_defersShow() {
        // Arrange: connection is not active initially

        // Act
        runOnMain { extendedEditText.requestShowKeyboardForControlledAnimation() }

        // Assert: should NOT show immediately
        verify(mockImm, never()).showSoftInput(eq(extendedEditText), any())

        // Act: simulate system calling onCreateInputConnection
        runOnMain { extendedEditText.onCreateInputConnection(EditorInfo()) }

        // Assert: should show after connection is created
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        verify(mockImm, times(1)).showSoftInput(extendedEditText, InputMethodManager.SHOW_IMPLICIT)
    }

    @Test
    fun replace_replacesTextAndMovesCursorToEnd() {
        runOnMain {
            extendedEditText.setText("initial")
            extendedEditText.replace("new text")
        }
        assertThat(extendedEditText.text.toString()).isEqualTo("new text")
        assertThat(extendedEditText.selectionStart).isEqualTo("new text".length)
        assertThat(extendedEditText.selectionEnd).isEqualTo("new text".length)
    }

    @Test
    fun replace_whenEmpty_setsTextAndMovesCursorToEnd() {
        runOnMain {
            extendedEditText.setText("")
            extendedEditText.replace("hello")
        }
        assertThat(extendedEditText.text.toString()).isEqualTo("hello")
        assertThat(extendedEditText.selectionStart).isEqualTo(5)
        assertThat(extendedEditText.selectionEnd).isEqualTo(5)
    }

    private fun <T> runOnMain(block: () -> T): T {
        var result: T? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result = block() }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private class TestActivityContext(base: Context) : ContextWrapper(base), ActivityContext {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateRegistryController = SavedStateRegistryController.create(this)

        override fun asContext(): Context = this

        init {
            savedStateRegistryController.performAttach()
            savedStateRegistryController.performRestore(null)
            lifecycleRegistry.currentState = Lifecycle.State.CREATED
            lifecycleRegistry.currentState = Lifecycle.State.STARTED
            lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }

        override fun getActivityComponent(): ActivityContextComponent =
            mock(ActivityContextComponent::class.java)

        override fun getDragLayer(): BaseDragLayer<*>? = null

        override fun getDeviceProfile(): DeviceProfile = mock(DeviceProfile::class.java)

        override fun getOnDeviceProfileChangeListeners(): List<OnDeviceProfileChangeListener> =
            mutableListOf()

        override fun getViewCache(): ViewCache = mock(ViewCache::class.java)

        override fun getOwnerCleanupSet(): WeakCleanupSet = mock(WeakCleanupSet::class.java)

        override val lifecycle: Lifecycle
            get() = lifecycleRegistry

        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateRegistryController.savedStateRegistry

        override fun hideKeyboard() {
            // Do nothing for testing
        }
    }
}
