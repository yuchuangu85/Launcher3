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

package com.android.launcher3.dragndrop

import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.DragEvent
import android.view.View
import androidx.test.filters.SmallTest
import com.android.launcher3.DragSource
import com.android.launcher3.DropTarget
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.Flags.FLAG_ENABLE_DRAG_START_END_MULTI_DISPATCH
import com.android.launcher3.Flags.FLAG_ENABLE_SYSTEM_DRAG
import com.android.launcher3.Flags.enableDragStartEndMultiDispatch
import com.android.launcher3.Flags.enableSystemDrag
import com.android.launcher3.dragndrop.DragController.DragListener
import com.android.launcher3.dragndrop.DragController.DragSessionListener
import com.android.launcher3.dragndrop.DragController.SystemDragHandler
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.TestActivityContext
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoMoreInteractions
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

/** Tests for {@link DragController}. */
@SmallTest
@RunWith(LauncherMultivalentJUnit::class)
class DragControllerTest {

    @get:Rule val context = TestActivityContext()
    @get:Rule val flags: SetFlagsRule = SetFlagsRule()
    @get:Rule val mockito = MockitoJUnit.rule()

    @Mock private lateinit var mockDragEvent: DragEvent
    @Mock private lateinit var mockDragListener: DragListener
    @Mock private lateinit var mockDragSessionListener: DragSessionListener
    @Mock private lateinit var mockSystemDragHandler1: SystemDragHandler
    @Mock private lateinit var mockSystemDragHandler2: SystemDragHandler

    private lateinit var controller: TestDragController

    @Before
    fun setUp() {
        controller = TestDragController(context)
    }

    @Test
    fun testConstructor() {
        // NOTE: The constructor registers the default handler for system-level drag events.
        assertEquals(
            if (enableSystemDrag()) listOf(context.activityComponent.systemDragController)
            else emptyList(),
            controller.mSystemDragHandlers,
        )
    }

    @Test
    @EnableFlags(FLAG_ENABLE_SYSTEM_DRAG)
    fun testOnDragEventCancelsDragWhenHandlersBecomeUninterested() {
        controller.addDragSessionListener(mockDragSessionListener)
        controller.addSystemDragHandler(mockSystemDragHandler1)
        controller.addSystemDragHandler(mockSystemDragHandler2)

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockSystemDragHandler2.onDrag(mockDragEvent)).thenReturn(false)
        whenever(mockSystemDragHandler1.onDrag(mockDragEvent)).then {
            controller.startDrag() != null
        }

        // Dispatch drag event. The drag controller should transition to a dragging state.
        assertTrue(controller.onDragEvent(mockDragEvent))
        assertTrue(controller.isDragging)
        verify(mockDragSessionListener).onDragSessionStart(any(), any())
        inOrder(mockSystemDragHandler1, mockSystemDragHandler2).apply {
            verify(mockSystemDragHandler2).onDrag(mockDragEvent)
            verify(mockSystemDragHandler1).onDrag(mockDragEvent)
        }

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_LOCATION)
        whenever(mockSystemDragHandler1.onDrag(mockDragEvent)).thenReturn(false)

        // Dispatch drag event. This should result in drag cancellation since the handler which
        // originally indicated interest in the drag sequence is no longer interested.
        assertFalse(controller.onDragEvent(mockDragEvent))
        verify(mockDragSessionListener).onDragSessionEnd()
        verify(mockSystemDragHandler1, times(2)).onDrag(mockDragEvent)
        verifyNoMoreInteractions(mockSystemDragHandler2)
    }

    @Test
    @DisableFlags(FLAG_ENABLE_SYSTEM_DRAG)
    fun testOnDragEventDoesntInteractWithHandlersWhenFlagIsDisabled() {
        controller.addSystemDragHandler(mockSystemDragHandler1)
        assertFalse(controller.onDragEvent(mockDragEvent))
        verifyNoInteractions(mockSystemDragHandler1)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_SYSTEM_DRAG)
    fun testOnDragEventFallsBackToLessRecentlyRegisteredHandlers() {
        controller.addSystemDragHandler(mockSystemDragHandler1)
        controller.addSystemDragHandler(mockSystemDragHandler2)

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockSystemDragHandler1.onDrag(mockDragEvent)).thenReturn(true)
        whenever(mockSystemDragHandler2.onDrag(mockDragEvent)).thenReturn(false)

        // Dispatch drag event. The drag event should be propagated to the less recently registered
        // handler after the most recently registered handler because the latter is uninterested.
        assertTrue(controller.onDragEvent(mockDragEvent))
        inOrder(mockSystemDragHandler1, mockSystemDragHandler2).apply {
            verify(mockSystemDragHandler2).onDrag(mockDragEvent)
            verify(mockSystemDragHandler1).onDrag(mockDragEvent)
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_SYSTEM_DRAG)
    fun testOnDragEventPrioritizesMostRecentlyRegisteredHandlers() {
        controller.addSystemDragHandler(mockSystemDragHandler1)
        controller.addSystemDragHandler(mockSystemDragHandler2)

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockSystemDragHandler2.onDrag(mockDragEvent)).thenReturn(true)

        // Dispatch drag event. The drag event should *not* be propagated to the less recently
        // registered handler because the most recently registered handler is interested.
        assertTrue(controller.onDragEvent(mockDragEvent))
        verify(mockSystemDragHandler2).onDrag(mockDragEvent)
        verifyNoInteractions(mockSystemDragHandler1)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_SYSTEM_DRAG)
    fun testOnDragEventDispatchesSubsequentEventsToInterestedHandlers() {
        controller.addSystemDragHandler(mockSystemDragHandler1)
        controller.addSystemDragHandler(mockSystemDragHandler2)

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockSystemDragHandler1.onDrag(mockDragEvent)).thenReturn(true)

        // Dispatch drag event. The drag event should be propagated to the less recently registered
        // handler after the most recently registered handler because the latter is uninterested.
        assertTrue(controller.onDragEvent(mockDragEvent))
        inOrder(mockSystemDragHandler1, mockSystemDragHandler2).apply {
            verify(mockSystemDragHandler2).onDrag(mockDragEvent)
            verify(mockSystemDragHandler1).onDrag(mockDragEvent)
        }

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_LOCATION)

        // Dispatch drag event. The drag event should only be propagated to the handler which
        // originally indicated interest in the drag sequence.
        assertTrue(controller.onDragEvent(mockDragEvent))
        verify(mockSystemDragHandler1, times(2)).onDrag(mockDragEvent)
        verifyNoMoreInteractions(mockSystemDragHandler2)

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_ENDED)

        // Dispatch drag event. The drag event should only be propagated to the handler which
        // indicated a continued interest in the drag sequence.
        assertTrue(controller.onDragEvent(mockDragEvent))
        verify(mockSystemDragHandler1, times(3)).onDrag(mockDragEvent)
        verifyNoMoreInteractions(mockSystemDragHandler2)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_SYSTEM_DRAG)
    fun testOnDragEventWithholdsSubsequentEventsFromUninterestedHandlers() {
        controller.addSystemDragHandler(mockSystemDragHandler1)
        controller.addSystemDragHandler(mockSystemDragHandler2)

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockSystemDragHandler1.onDrag(mockDragEvent)).thenReturn(true)

        // Dispatch drag event. The drag event should be propagated to the less recently registered
        // handler after the most recently registered handler because the latter is uninterested.
        assertTrue(controller.onDragEvent(mockDragEvent))
        inOrder(mockSystemDragHandler1, mockSystemDragHandler2).apply {
            verify(mockSystemDragHandler2).onDrag(mockDragEvent)
            verify(mockSystemDragHandler1).onDrag(mockDragEvent)
        }

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_LOCATION)
        whenever(mockSystemDragHandler1.onDrag(mockDragEvent)).thenReturn(false)

        // Dispatch drag event. The drag event should only be propagated to the handler which
        // originally indicated interest in the drag sequence.
        assertFalse(controller.onDragEvent(mockDragEvent))
        verify(mockSystemDragHandler1, times(2)).onDrag(mockDragEvent)
        verifyNoMoreInteractions(mockSystemDragHandler2)

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_ENDED)

        // Dispatch drag event. The drag event should not be propagated since the handler which
        // originally indicated interest in the drag sequence has not indicated continued interest.
        assertFalse(controller.onDragEvent(mockDragEvent))
        verifyNoMoreInteractions(mockSystemDragHandler1)
        verifyNoMoreInteractions(mockSystemDragHandler2)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_SYSTEM_DRAG)
    fun testOnDragEventWontCrashWithoutRegisteredHandlers() {
        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)

        // Dispatch drag event prior to any handler registration.
        assertFalse(controller.onDragEvent(mockDragEvent))
        verifyNoInteractions(mockSystemDragHandler1)
        verifyNoInteractions(mockSystemDragHandler2)

        controller.addSystemDragHandler(mockSystemDragHandler1)
        controller.addSystemDragHandler(mockSystemDragHandler2)
        controller.removeSystemDragHandler(mockSystemDragHandler1)
        controller.removeSystemDragHandler(mockSystemDragHandler2)

        // Dispatch drag event after removing all registered handlers.
        assertFalse(controller.onDragEvent(mockDragEvent))
        verifyNoInteractions(mockSystemDragHandler1)
        verifyNoInteractions(mockSystemDragHandler2)
    }

    @Test
    @DisableFlags(FLAG_ENABLE_DRAG_START_END_MULTI_DISPATCH)
    fun testDragListenerEventsWithFlagDisabled() {
        testDragListenerEvents(useSystemDrag = false)
        testDragListenerEvents(useSystemDrag = true, useExternalSource = true)
        testDragListenerEvents(useSystemDrag = true, useExternalSource = false)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_DRAG_START_END_MULTI_DISPATCH)
    fun testDragListenerEventsWithFlagEnabled() {
        testDragListenerEvents(useSystemDrag = false)
        testDragListenerEvents(useSystemDrag = true, useExternalSource = true)
        testDragListenerEvents(useSystemDrag = true, useExternalSource = false)
    }

    private fun testDragListenerEvents(useSystemDrag: Boolean, useExternalSource: Boolean = false) {
        with(controller) {
            mOptions = mock()
            mDragDriver = mock<DragDriver>()
            mDragObject = mock<DragObject>().apply { dragView = mock() }

            val mockListener = mock<DragListener>().also(::addDragListener)
            val mockSessionListener = mock<DragSessionListener>().also(::addDragSessionListener)

            val isDragWithinWindow = AtomicBoolean(!useExternalSource)
            whenever(mDragDriver.isDragWithinWindow).thenAnswer { isDragWithinWindow.get() }
            mDragObject.isDragWithinWindow = mDragDriver.isDragWithinWindow

            // Step 1: Drag start.
            callOnDragStart()
            verify(mockSessionListener).onDragSessionStart(mDragObject, mOptions)
            if (!enableDragStartEndMultiDispatch() || isDragWithinWindow.get()) {
                verify(mockListener).onDragStart(mDragObject, mOptions)
            }
            verifyNoMoreInteractions(mockListener, mockSessionListener)
            clearInvocations(mockListener, mockSessionListener)

            // Step 2: Drag enter.
            if (useSystemDrag && !isDragWithinWindow.get()) {
                isDragWithinWindow.set(true)
                onDriverDragEnterWindow()
                if (enableDragStartEndMultiDispatch()) {
                    verify(mockListener).onDragStart(mDragObject, mOptions)
                }
                verifyNoMoreInteractions(mockListener, mockSessionListener)
                clearInvocations(mockListener, mockSessionListener)
            }

            // Step 3: Drag exit.
            if (useSystemDrag) {
                isDragWithinWindow.set(false)
                onDriverDragExitWindow()
                if (enableDragStartEndMultiDispatch()) {
                    verify(mockListener).onDragEnd()
                }
                verifyNoMoreInteractions(mockListener, mockSessionListener)
                clearInvocations(mockListener, mockSessionListener)
            }

            // Step 4: Drag re-enter.
            if (useSystemDrag) {
                isDragWithinWindow.set(true)
                onDriverDragEnterWindow()
                if (enableDragStartEndMultiDispatch()) {
                    verify(mockListener).onDragStart(mDragObject, mOptions)
                }
                verifyNoMoreInteractions(mockListener, mockSessionListener)
                clearInvocations(mockListener, mockSessionListener)
            }

            // Step 5. Drag re-exit.
            if (useSystemDrag) {
                isDragWithinWindow.set(false)
                onDriverDragExitWindow()
                if (enableDragStartEndMultiDispatch()) {
                    verify(mockListener).onDragEnd()
                }
                verifyNoMoreInteractions(mockListener, mockSessionListener)
                clearInvocations(mockListener, mockSessionListener)
            }

            // Step 6: Drag end.
            endDrag()
            if (!enableDragStartEndMultiDispatch() || !useSystemDrag) {
                verify(mockListener).onDragEnd()
            }
            verify(mockSessionListener).onDragSessionEnd()
            verifyNoMoreInteractions(mockListener, mockSessionListener)
            clearInvocations(mockListener, mockSessionListener)
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_SYSTEM_DRAG)
    fun testRemoveSystemDragHandlerCancelsDrag() {
        controller.addDragSessionListener(mockDragSessionListener)
        controller.addSystemDragHandler(mockSystemDragHandler1)
        controller.addSystemDragHandler(mockSystemDragHandler2)

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockSystemDragHandler2.onDrag(mockDragEvent)).thenReturn(false)
        whenever(mockSystemDragHandler1.onDrag(mockDragEvent)).then {
            controller.startDrag() != null
        }

        // Dispatch drag event. The drag controller should transition to a dragging state.
        assertTrue(controller.onDragEvent(mockDragEvent))
        assertTrue(controller.isDragging)
        verify(mockDragSessionListener).onDragSessionStart(any(), any())
        inOrder(mockSystemDragHandler1, mockSystemDragHandler2).apply {
            verify(mockSystemDragHandler2).onDrag(mockDragEvent)
            verify(mockSystemDragHandler1).onDrag(mockDragEvent)
        }

        // Remove the handler which did *not* originally indicate interest in the drag sequence.
        // This should *not* result in drag cancellation.
        controller.removeSystemDragHandler(mockSystemDragHandler2)
        verifyNoMoreInteractions(mockDragListener)
        verifyNoMoreInteractions(mockSystemDragHandler1)
        verifyNoMoreInteractions(mockSystemDragHandler2)

        // Remove the handler which *did* originally indicate interest in the drag sequence.
        // This *should* result in drag cancellation.
        controller.removeSystemDragHandler(mockSystemDragHandler1)
        verify(mockDragSessionListener).onDragSessionEnd()
        verifyNoMoreInteractions(mockSystemDragHandler1)
        verifyNoMoreInteractions(mockSystemDragHandler2)
    }

    private class TestDragController(context: TestActivityContext) : DragController(context) {
        override fun exitDrag() {}

        override fun getDefaultDropTarget(dropCoordinates: IntArray?): DropTarget =
            mock<DropTarget>()

        fun startDrag() =
            startDrag(
                mock<Drawable>(),
                mock<DraggableView>(),
                /*dragLayerX=*/ 0,
                /*dragLayerY=*/ 0,
                mock<DragSource>(),
                mock<ItemInfo>(),
                /*dragRegion=*/ Rect(),
                /*initialDragViewScale=*/ 1.0f,
                /*dragViewScaleOnDrop=*/ 1.0f,
                mock<DragOptions>(),
            )

        override fun startDrag(
            drawable: Drawable?,
            view: View?,
            originalView: DraggableView?,
            dragLayerX: Int,
            dragLayerY: Int,
            source: DragSource?,
            dragInfo: ItemInfo?,
            dragRegion: Rect?,
            initialDragViewScale: Float,
            dragViewScaleOnDrop: Float,
            options: DragOptions?,
        ): DragView =
            mock<DragView>().also { dv ->
                mDragDriver = DragDriver.create(this, options, source is SystemDragListener) {}
                mDragObject =
                    mock<DragObject>().apply {
                        dragSource = source
                        dragView = dv
                    }
                mOptions = options
                callOnDragStart()
            }
    }
}
