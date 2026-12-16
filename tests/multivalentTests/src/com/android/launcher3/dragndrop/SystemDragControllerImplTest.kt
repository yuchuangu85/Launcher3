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

import android.content.ClipData
import android.content.ClipDescription
import android.content.ContentResolver.SCHEME_CONTENT
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.DragEvent
import android.view.SurfaceControl
import android.view.View.DRAG_FLAG_DISABLE_DEFAULT_POINTER_ICON
import android.view.View.DRAG_FLAG_GLOBAL
import android.view.View.DRAG_FLAG_GLOBAL_URI_READ
import android.view.View.DRAG_FLAG_GLOBAL_URI_WRITE
import android.view.View.DRAG_FLAG_OPAQUE
import android.view.View.DRAG_FLAG_REQUEST_SURFACE_FOR_RETURN_ANIMATION
import android.view.View.DragShadowBuilder
import android.widget.ImageView
import androidx.core.net.toUri
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags.FLAG_ENABLE_SYSTEM_DRAG
import com.android.launcher3.Flags.FLAG_ENABLE_SYSTEM_DRAG_OF_WRAPPED_ITEM_INFO
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APP_GROUP
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FOLDER
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.views.ActivityContext
import java.util.function.Consumer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.Mock
import org.mockito.Mockito.verify
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

/** Tests for {@link SystemDragControllerImpl}. */
@SmallTest
@EnableFlags(FLAG_ENABLE_SYSTEM_DRAG)
@RunWith(LauncherMultivalentJUnit::class)
class SystemDragControllerImplTest {

    @get:Rule val app = SandboxApplication()
    @get:Rule val flags = SetFlagsRule()
    @get:Rule val mockito = MockitoJUnit.rule()

    @Mock private lateinit var mockContext: ActivityContext
    @Mock private lateinit var mockDragEvent: DragEvent
    @Mock private lateinit var mockFileOperationServiceProxy: FileOperationServiceProxy
    @Mock private lateinit var mockSystemDragListener: SystemDragListener
    @Mock private lateinit var mockSystemDragListenerFactory: SystemDragListener.Factory
    @Mock private lateinit var mockTransactionSupplier: () -> SurfaceControl.Transaction

    private lateinit var controller: SystemDragControllerImpl

    @Before
    fun setUp() {
        initMock(mockContext)
        initMock(mockFileOperationServiceProxy)
        initMock(mockSystemDragListener)
        initMock(mockSystemDragListenerFactory)

        controller =
            SystemDragControllerImpl(
                mockContext,
                mockFileOperationServiceProxy,
                mockSystemDragListenerFactory,
                isHomeScreenFilesFeatureEnabled = true,
                mockTransactionSupplier,
            )
    }

    @Test
    fun testDragEndedCallback() {
        val dragView = mock<DragView>()
        val dragSurface = mock<SurfaceControl>()
        val mockTransaction = mock<SurfaceControl.Transaction>()
        whenever(mockTransactionSupplier.invoke()).thenReturn(mockTransaction)
        whenever(mockTransaction.addTransactionCompletedListener(anyOrNull(), anyOrNull()))
            .thenAnswer {
                val consumer = it.arguments[1] as Consumer<SurfaceControl.TransactionStats?>
                consumer.accept(null)
                mockTransaction
            }
        whenever(mockTransaction.remove(anyOrNull())).thenReturn(mockTransaction)

        val dragEndedCallbackCaptor = argumentCaptor<(DragEvent, DragView?) -> Unit>()

        // Start drag to trigger listener creation and callback registration.
        testDragStart()

        verify(mockSystemDragListener).setDragEndedCallback(dragEndedCallbackCaptor.capture())

        val mockDragEvent = mock<DragEvent>()
        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_ENDED)
        whenever(mockDragEvent.dragSurface).thenReturn(dragSurface)

        // Stub the mock listener to invoke the callback when onDrag(ACTION_DRAG_ENDED) is called.
        whenever(mockSystemDragListener.onDrag(mockDragEvent)).thenAnswer {
            dragEndedCallbackCaptor.firstValue.invoke(mockDragEvent, dragView)
            true
        }

        // Trigger the end of drag via the controller, which should delegate to the listener.
        assertTrue(controller.onDrag(mockDragEvent))

        assertTrue(mockContext.dragController.mDragObject.deferDragViewCleanupPostAnimation)
        verify(mockTransaction).remove(dragSurface)
        verify(mockTransaction).apply()

        // Verify onDeferredEndDrag() is called after transaction is completed.
        verify(mockContext.dragController).onDeferredEndDrag(dragView)
    }

    @Test
    fun testDragContinue() {
        testDragStart()
        clearInvocations(mockSystemDragListener)

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_LOCATION)
        whenever(mockContext.dragController.isDragging).thenReturn(true)

        // NOTE: Fulfillment is delegated to the system drag listener.
        assertTrue(controller.onDrag(mockDragEvent))
        verify(mockSystemDragListener).onDrag(mockDragEvent)

        whenever(mockContext.dragController.isDragging).thenReturn(false)

        // NOTE: Fulfillment is delegated to the system drag listener.
        assertTrue(controller.onDrag(mockDragEvent))
        verify(mockSystemDragListener, times(2)).onDrag(mockDragEvent)
    }

    @Test
    fun testDragStart() {
        val clipDescription =
            ClipDescription("", arrayOf("mimeType")).apply {
                ClipData(this, ClipData.Item("$SCHEME_CONTENT://...".toUri())) // Associate URI.
            }

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockDragEvent.clipDescription).thenReturn(clipDescription)
        whenever(mockContext.dragController.isDragging).thenReturn(false)

        // NOTE: Fulfillment is delegated to the system drag listener.
        assertTrue(controller.onDrag(mockDragEvent))
        verify(mockSystemDragListener).onDrag(mockDragEvent)
    }

    @Test
    fun testDragStartAfterCleanup() {
        testDragStart()
        verify(mockSystemDragListener).setDragEndedCallback(anyOrNull())

        val cleanupCallbackCaptor = ArgumentCaptor.forClass(Runnable::class.java)
        verify(mockSystemDragListener).setCleanupCallback(cleanupCallbackCaptor.capture())
        cleanupCallbackCaptor.value.run()

        val oldMockSystemDragListener = mockSystemDragListener
        mockSystemDragListener = mock<SystemDragListener>().apply(this::initMock)

        testDragStart()
        verifyNoMoreInteractions(oldMockSystemDragListener)
    }

    @Test
    fun testDragStartWhenActionIsNotStarted() {
        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_LOCATION)
        whenever(mockContext.dragController.isDragging).thenReturn(false)

        // NOTE: Fulfillment is *not* delegated to the system drag listener.
        assertFalse(controller.onDrag(mockDragEvent))
        verifyNoInteractions(mockSystemDragListener)
    }

    @Test
    fun testDragStartWhenAlreadyDragging() {
        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockContext.dragController.isDragging).thenReturn(true)

        // NOTE: Fulfillment is *not* delegated to the system drag listener.
        assertFalse(controller.onDrag(mockDragEvent))
        verifyNoInteractions(mockSystemDragListener)
    }

    @Test
    @DisableFlags(FLAG_ENABLE_SYSTEM_DRAG_OF_WRAPPED_ITEM_INFO)
    fun testDragStartWhenClipDataContainsWrappedItemInfoAndFlagIsDisabled() {
        testDragStartWhenClipDataContainsWrappedItemInfo(expectSuccess = false)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_SYSTEM_DRAG_OF_WRAPPED_ITEM_INFO)
    fun testDragStartWhenClipDataContainsWrappedItemInfoAndFlagIsEnabled() {
        testDragStartWhenClipDataContainsWrappedItemInfo(expectSuccess = true)
    }

    private fun testDragStartWhenClipDataContainsWrappedItemInfo(expectSuccess: Boolean) {
        testDragStartWhenClipDataContainsWrappedItemInfo(ITEM_TYPE_APP_GROUP, expectSuccess)
        clearInvocations(mockSystemDragListener)

        testDragStartWhenClipDataContainsWrappedItemInfo(ITEM_TYPE_APPLICATION, expectSuccess)
        clearInvocations(mockSystemDragListener)

        testDragStartWhenClipDataContainsWrappedItemInfo(ITEM_TYPE_DEEP_SHORTCUT, expectSuccess)
        clearInvocations(mockSystemDragListener)

        testDragStartWhenClipDataContainsWrappedItemInfo(ITEM_TYPE_FOLDER, expectSuccess)
        clearInvocations(mockSystemDragListener)
    }

    private fun testDragStartWhenClipDataContainsWrappedItemInfo(
        itemType: Int,
        expectSuccess: Boolean,
    ) {
        val item = mock<ItemInfo>().apply { this.itemType = itemType }
        val mimeType = BaseItemDragListener.getInternalMimeTypeForItem(item)
        val clipDescription = ClipDescription("", arrayOf(mimeType))

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockDragEvent.clipDescription).thenReturn(clipDescription)
        whenever(mockContext.dragController.isDragging).thenReturn(false)

        // NOTE: Fulfillment is conditionally delegated to the system drag listener.
        assertEquals(expectSuccess, controller.onDrag(mockDragEvent))
        verify(mockSystemDragListener, if (expectSuccess) times(1) else never())
            .onDrag(mockDragEvent)
    }

    @Test
    fun testDragStartWhenClipDataDoesNotContainContentUri() {
        val clipDescription =
            ClipDescription("", arrayOf("mimeType")).apply {
                ClipData(this, ClipData.Item("foo://...".toUri())) // Associate URI.
            }

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockDragEvent.clipDescription).thenReturn(clipDescription)
        whenever(mockContext.dragController.isDragging).thenReturn(false)

        // NOTE: Fulfillment is *not* delegated to the system drag listener.
        assertFalse(controller.onDrag(mockDragEvent))
        verifyNoInteractions(mockSystemDragListener)
    }

    @Test
    fun testDragStartWhenClipDescriptionIsNotSupported() {
        val clipDescription =
            ClipDescription("", arrayOf("mimeType")).apply {
                ClipData(this, ClipData.Item("$SCHEME_CONTENT://...".toUri())) // Associate URI.
            }

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockDragEvent.clipDescription).thenReturn(clipDescription)
        whenever(mockContext.dragController.isDragging).thenReturn(false)
        whenever(mockFileOperationServiceProxy.isSupportedUntrusted(any())).thenReturn(false)

        // NOTE: Fulfillment is *not* delegated to the system drag listener.
        assertFalse(controller.onDrag(mockDragEvent))
        verifyNoInteractions(mockSystemDragListener)
    }

    @Test
    fun testDragStartWhenMimeTypeIsTextIntent() {
        testDragStartWhenMimeTypeIsUnsupported(ClipDescription.MIMETYPE_TEXT_INTENT)
    }

    @Test
    fun testDragStartWhenMimeTypeIsApplicationActivity() {
        testDragStartWhenMimeTypeIsUnsupported(ClipDescription.MIMETYPE_APPLICATION_ACTIVITY)
    }

    @Test
    fun testDragStartWhenMimeTypeIsApplicationShortcut() {
        testDragStartWhenMimeTypeIsUnsupported(ClipDescription.MIMETYPE_APPLICATION_SHORTCUT)
    }

    @Test
    fun testDragStartWhenMimeTypeIsApplicationTask() {
        testDragStartWhenMimeTypeIsUnsupported(ClipDescription.MIMETYPE_APPLICATION_TASK)
    }

    private fun testDragStartWhenMimeTypeIsUnsupported(mimeType: String) {
        val clipDescription =
            ClipDescription("", arrayOf(mimeType)).apply {
                ClipData(this, ClipData.Item("$SCHEME_CONTENT://...".toUri())) // Associate URI.
            }

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockDragEvent.clipDescription).thenReturn(clipDescription)
        whenever(mockContext.dragController.isDragging).thenReturn(false)

        // NOTE: Fulfillment is *not* delegated to the system drag listener.
        assertFalse(controller.onDrag(mockDragEvent))
        verifyNoInteractions(mockSystemDragListener)
    }

    @Test
    fun testDragStartWhenHomeScreenFilesFeatureIsDisabled() {
        controller =
            SystemDragControllerImpl(
                mockContext,
                mockFileOperationServiceProxy,
                mockSystemDragListenerFactory,
                isHomeScreenFilesFeatureEnabled = false,
                mockTransactionSupplier,
            )

        val clipDescription =
            ClipDescription("", arrayOf("mimeType")).apply {
                ClipData(this, ClipData.Item("$SCHEME_CONTENT://...".toUri())) // Associate URI.
            }

        whenever(mockDragEvent.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(mockDragEvent.clipDescription).thenReturn(clipDescription)
        whenever(mockContext.dragController.isDragging).thenReturn(false)

        // Drag should not occur if the home screen files feature is disabled.
        assertFalse(controller.onDrag(mockDragEvent))
        verifyNoInteractions(mockSystemDragListener)
    }

    @Test
    fun testStartDragWithAccessibleDrag() {
        testStartDrag(
            withDragOptions = mock<DragOptions>().apply { isAccessibleDrag = true },
            withStartSystemDragSuccess = false,
        )
    }

    @Test
    fun testStartDragWithKeyboardDrag() {
        testStartDrag(
            withDragOptions = mock<DragOptions>().apply { isKeyboardDrag = true },
            withStartSystemDragSuccess = false,
        )
    }

    @Test
    fun testStartDragWithSimulatedDndStartPoint() {
        testStartDrag(
            withDragOptions = mock<DragOptions>().apply { simulatedDndStartPoint = mock() },
            withStartSystemDragSuccess = true,
        )
    }

    @Test
    fun testStartDragWithStartSystemDragFailure() {
        testStartDrag(withDragOptions = mock<DragOptions>(), withStartSystemDragSuccess = false)
    }

    @Test
    fun testStartDragWithStartSystemDragSuccess() {
        testStartDrag(withDragOptions = mock<DragOptions>(), withStartSystemDragSuccess = true)
    }

    private fun testStartDrag(withDragOptions: DragOptions, withStartSystemDragSuccess: Boolean) {
        val dragShadowBuilder = argumentCaptor<DragShadowBuilder>()
        val dragView = mock<DragView>()
        val onAlphaChangeListener = argumentCaptor<Consumer<Float>>()
        val screenPos =
            withDragOptions.simulatedDndStartPoint ?: mockContext.dragController.downPoint
        val systemDragListener = mock<SystemDragListener>()
        val params =
            mock<SystemDragParams>().apply {
                whenever(clipData).thenReturn(mock())
                whenever(dragImage).thenReturn(mock())
                whenever(dragOptions).thenReturn(withDragOptions)
                whenever(extraDragFlags)
                    .thenReturn(
                        DRAG_FLAG_GLOBAL or DRAG_FLAG_GLOBAL_URI_READ or DRAG_FLAG_GLOBAL_URI_WRITE
                    )
            }

        whenever(
                mockContext.dragLayer.startDragAndDrop(
                    eq(params.clipData),
                    dragShadowBuilder.capture(),
                    /*localState=*/ isNull(),
                    eq(
                        DRAG_FLAG_DISABLE_DEFAULT_POINTER_ICON or
                            DRAG_FLAG_GLOBAL or
                            DRAG_FLAG_GLOBAL_URI_READ or
                            DRAG_FLAG_GLOBAL_URI_WRITE or
                            DRAG_FLAG_OPAQUE or
                            DRAG_FLAG_REQUEST_SURFACE_FOR_RETURN_ANIMATION
                    ),
                )
            )
            .thenReturn(withStartSystemDragSuccess)

        whenever(mockSystemDragListenerFactory.create(::ImageView, params))
            .thenReturn(systemDragListener)
        whenever(systemDragListener.startDrag(screenPos)).thenReturn(dragView)
        mockContext.dragController.mDragObject.dragView = dragView

        // NOTE: Drag view is returned when the sequence starts successfully.
        val expectedResult =
            if (withDragOptions.isAccessibleDrag || withDragOptions.isKeyboardDrag) null
            else dragView
        assertEquals(expectedResult, controller.startDrag(params))

        // NOTE: Drag is cancelled when the system-level sequence fails to start successfully.
        val expectedCancellation =
            times(if (expectedResult != null && !withStartSystemDragSuccess) 1 else 0)
        verify(mockContext.dragController, expectedCancellation).cancelDrag()

        // NOTE: System-level drag shadow opacity is synchronized with the launcher's internal drag
        // view when the sequence starts successfully.
        if (expectedResult != null && withStartSystemDragSuccess) {
            verify(dragView).addOnAlphaChangeListener(onAlphaChangeListener.capture())
            onAlphaChangeListener.firstValue.accept(0.5f)
            verify(mockContext.dragLayer).updateDragShadow(dragShadowBuilder.firstValue)
        } else {
            verify(dragView, times(0)).addOnAlphaChangeListener(anyOrNull())
            verify(mockContext.dragLayer, times(0)).updateDragShadow(anyOrNull())
        }
    }

    private fun initMock(mockContext: ActivityContext) {
        val mockDragController = mock<DragController>()
        whenever(mockContext.dragController).thenReturn(mockDragController)
        whenever(mockDragController.downPoint).thenReturn(mock())
        mockDragController.mDragObject = mock()
        whenever(mockContext.dragLayer).thenReturn(mock())
    }

    private fun initMock(mockFileOperationServiceProxy: FileOperationServiceProxy) {
        whenever(mockFileOperationServiceProxy.isSupportedUntrusted(any())).thenReturn(true)
    }

    private fun initMock(mockSystemDragListener: SystemDragListener) {
        whenever(mockSystemDragListener.onDrag(mockDragEvent)).thenReturn(true)
    }

    private fun initMock(mockSystemDragListenerFactory: SystemDragListener.Factory) {
        whenever(mockSystemDragListenerFactory.create(any(), anyOrNull())).thenAnswer {
            mockSystemDragListener
        }
    }
}
