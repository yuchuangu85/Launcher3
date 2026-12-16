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

package com.android.launcher3.folder

import android.content.ComponentName
import android.graphics.Point
import android.os.Process
import android.os.UserHandle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Alarm
import com.android.launcher3.BubbleTextView
import com.android.launcher3.DragSource
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APP_GROUP
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FILE_SYSTEM_FILE
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FILE_SYSTEM_FOLDER
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FOLDER
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_SYSTEM_DRAG
import com.android.launcher3.OnAlarmListener
import com.android.launcher3.R
import com.android.launcher3.anim.AnimatedFloat
import com.android.launcher3.celllayout.board.FolderPoint
import com.android.launcher3.dragndrop.DragController
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.dragndrop.DragView
import com.android.launcher3.dragndrop.SystemDragItemInfo
import com.android.launcher3.dragndrop.SystemDragItemInfo.EmptyPayload
import com.android.launcher3.dragndrop.SystemDragItemInfo.ItemInfoPayload
import com.android.launcher3.dragndrop.SystemDragItemInfo.UriListPayload
import com.android.launcher3.folder.Folder.MIN_CONTENT_DIMEN
import com.android.launcher3.folder.Folder.ON_EXIT_CLOSE_DELAY
import com.android.launcher3.folder.Folder.SCROLL_LEFT
import com.android.launcher3.folder.Folder.SCROLL_NONE
import com.android.launcher3.folder.Folder.STATE_ANIMATING
import com.android.launcher3.folder.Folder.STATE_CLOSED
import com.android.launcher3.homescreenfiles.HomeScreenFilesUtils
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.touch.CustomEventsTouchHandler
import com.android.launcher3.util.MultiPropertyFactory
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestActivityContext
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertNotNull
import junit.framework.TestCase.assertNull
import junit.framework.TestCase.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doNothing
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Tests for [Folder] */
@SmallTest
@RunWith(AndroidJUnit4::class)
class FolderTest {

    @get:Rule val app = SandboxApplication().withModelDependency()
    @get:Rule val context = TestActivityContext(app)

    private lateinit var folder: Folder

    @Before
    fun <T : DragController> setUp() {
        folder = spy(Folder(context, null))
    }

    @Test
    fun undoAFolderWith1IconWhenOnDropCompletedIsCalled() {
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        folder.mInfo = folderInfo
        folder.mInfo.getContents().removeAt(0)
        folder.mContent = mock<FolderPagedView>()
        val dragLayout = mock<View>()
        val dragObject = mock<DragObject>()
        folder.deleteFolderOnDropCompleted = false

        folder.onDropCompleted(dragLayout, dragObject, true)

        verify(folder, times(1)).replaceFolderWithFinalItem()
        assertEquals(folder.deleteFolderOnDropCompleted, false)
    }

    @Test
    fun doNotUndoAFolderWith2IconsWhenOnDropCompletedIsCalled() {
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        folder.mInfo = folderInfo
        folder.mContent = mock<FolderPagedView>()
        val dragLayout = mock<View>()
        val dragObject = mock<DragObject>()
        folder.deleteFolderOnDropCompleted = false

        folder.onDropCompleted(dragLayout, dragObject, true)

        verify(folder, times(0)).replaceFolderWithFinalItem()
        assertEquals(folder.deleteFolderOnDropCompleted, false)
    }

    @Test
    fun testThatWeAcceptValidItemTypeITEM_TYPE_APPLICATION() {
        val itemInfo = mock<ItemInfo>()
        itemInfo.itemType = ITEM_TYPE_APPLICATION

        val willAcceptResult = Folder.willAccept(itemInfo)

        assertTrue(willAcceptResult)
    }

    @Test
    fun testThatWeAcceptValidItemTypeITEM_TYPE_DEEP_SHORTCUT() {
        val itemInfo = mock<ItemInfo>()
        itemInfo.itemType = ITEM_TYPE_DEEP_SHORTCUT

        val willAcceptResult = Folder.willAccept(itemInfo)

        assertTrue(willAcceptResult)
    }

    @Test
    fun testThatWeAcceptValidItemTypeITEM_TYPE_APP_GROUP() {
        val itemInfo = mock<ItemInfo>()
        itemInfo.itemType = ITEM_TYPE_APP_GROUP

        val willAcceptResult = Folder.willAccept(itemInfo)

        assertTrue(willAcceptResult)
    }

    @Test
    fun testThatWeDoNotAcceptInvalidItemTypeITEM_TYPE_APPWIDGET() {
        val itemInfo = mock<ItemInfo>()
        itemInfo.itemType = ITEM_TYPE_APPWIDGET

        val willAcceptResult = Folder.willAccept(itemInfo)

        assertFalse(willAcceptResult)
    }

    @Test
    fun testThatWeDoNotAcceptInvalidItemTypeITEM_TYPE_FOLDER() {
        val itemInfo = mock<ItemInfo>()
        itemInfo.itemType = ITEM_TYPE_FOLDER

        val willAcceptResult = Folder.willAccept(itemInfo)

        assertFalse(willAcceptResult)
    }

    @Test
    fun testThatWeConditionallyAcceptSystemDragPayloads() {
        val item = SystemDragItemInfo()

        assertFalse(Folder.willAccept(item))
        assertFalse(Folder.willAccept(item.apply { itemTypeHint = ITEM_TYPE_SYSTEM_DRAG }))
        assertFalse(Folder.willAccept(item.apply { itemTypeHint = ITEM_TYPE_FILE_SYSTEM_FILE }))
        assertFalse(Folder.willAccept(item.apply { itemTypeHint = ITEM_TYPE_FILE_SYSTEM_FOLDER }))
        assertFalse(Folder.willAccept(item.apply { itemTypeHint = ITEM_TYPE_FOLDER }))

        assertTrue(Folder.willAccept(item.apply { itemTypeHint = ITEM_TYPE_APPLICATION }))
        assertTrue(Folder.willAccept(item.apply { itemTypeHint = ITEM_TYPE_APP_GROUP }))
        assertTrue(Folder.willAccept(item.apply { itemTypeHint = ITEM_TYPE_DEEP_SHORTCUT }))
    }

    @Test
    fun weShouldNotAnimateOpenIfItemsIsNullOrLessThanOrEqualTo1() {
        folder.mInfo = mock<FolderInfo>()
        val shouldAnimateOpenResult = folder.shouldAnimateOpen(null)

        assertFalse(shouldAnimateOpenResult)
        assertFalse(folder.shouldAnimateOpen(arrayListOf<ItemInfo>(mock<ItemInfo>())))
    }

    @Test
    fun weShouldAnimateOpenIfItemsGreaterThan1() {
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        folder.mInfo = folderInfo

        val shouldAnimateOpenResult = folder.shouldAnimateOpen(folder.mInfo.getContents())

        assertTrue(shouldAnimateOpenResult)
    }

    @Test
    fun shouldBeTrueIfThereIsAnOpenFolder() {
        val closeOpenFolderResult = folder.closeOpenFolder(mock<Folder>())

        assertTrue(closeOpenFolderResult)
    }

    @Test
    fun shouldBeFalseIfTheOpenFolderIsThisFolder() {
        val closeOpenFolderResult = folder.closeOpenFolder(folder)

        assertFalse(closeOpenFolderResult)
    }

    @Test
    fun shouldBeFalseIfThereIsNotAnOpenFolder() {
        val closeOpenFolderResult = folder.closeOpenFolder(null)

        assertFalse(closeOpenFolderResult)
    }

    @Test
    fun ifDragIsInProgressWeShouldSetMItemAddedBackToSelfViaIconToTrue() {
        folder.itemAddedBackToSelfViaIcon = false
        folder.isDragInProgress = true

        folder.notifyDrop()

        assertTrue(folder.itemAddedBackToSelfViaIcon)
    }

    @Test
    fun ifDragIsNotInProgressWeShouldNotSetMItemAddedBackToSelfViaIconToTrue() {
        folder.itemAddedBackToSelfViaIcon = false
        folder.isDragInProgress = false

        folder.notifyDrop()

        assertFalse(folder.itemAddedBackToSelfViaIcon)
    }

    @Test
    fun ifLauncherDraggingIsNotEnabledOnLongClickShouldReturnTrue() {
        whenever(folder.isLauncherDraggingEnabled).thenReturn(false)

        val onLongClickResult = folder.onLongClick(mock<View>())

        assertTrue(onLongClickResult)
    }

    @Test
    fun ifLauncherDraggingIsEnabledWeShouldReturnStartDragResult() {
        whenever(folder.isLauncherDraggingEnabled).thenReturn(true)
        val viewMock = mock<View>()
        val dragOptions = mock<DragOptions>()

        val onLongClickResult = folder.onLongClick(viewMock)

        assertEquals(onLongClickResult, folder.startDrag(viewMock, dragOptions))
        verify(folder, times(1)).startDrag(viewMock, dragOptions)
    }

    @Test
    fun verifyStartDragWorksAsIntendedWhenViewIsInstanceofItemInfo() {
        val itemInfo = ItemInfo()
        itemInfo.rank = 5
        val viewMock = mock<View>()
        val dragOptions = DragOptions()
        whenever(viewMock.tag).thenReturn(itemInfo)

        folder.startDrag(viewMock, dragOptions)

        assertEquals(folder.mEmptyCellRank, 5)
        assertEquals(folder.currentDragView, viewMock)
        verify(folder, times(1)).addDragSessionListener(dragOptions)
        verify(folder, times(1)).callBeginDragShared(viewMock, dragOptions)
    }

    @Test
    fun verifyStartDragWorksAsIntendedWhenViewIsNotInstanceofItemInfo() {
        val viewMock = mock<View>()
        val dragOptions = DragOptions()

        folder.startDrag(viewMock, dragOptions)

        verify(folder, times(0)).addDragSessionListener(dragOptions)
        verify(folder, times(0)).callBeginDragShared(viewMock, dragOptions)
    }

    @Test
    fun verifyThatOnDragSessionStartHasAnEffectIfDragSourceIsThisFolder() {
        folder.itemsInvalidated = false
        folder.isDragInProgress = false
        folder.itemAddedBackToSelfViaIcon = true
        folder.currentDragView = mock<View>()
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        folder.mInfo = spy(folderInfo)
        val dragObject = DragObject(context)
        dragObject.dragInfo = mock<ItemInfo>()
        folder.mContent = mock<FolderPagedView>()
        folder.mFolderIcon = mock<FolderIcon>()
        dragObject.dragSource = folder

        folder.onDragSessionStart(dragObject, DragOptions())

        verify(folder.mContent, times(1)).removeItem(folder.currentDragView)
        verify(folder, times(1)).removeFolderContent(true, dragObject.dragInfo)
        assertTrue(folder.itemsInvalidated)
        assertTrue(folder.isDragInProgress)
        assertFalse(folder.itemAddedBackToSelfViaIcon)
    }

    @Test
    fun verifyThatOnDragSessionStartHasNoEffectsIfDragSourceIsNotThisFolder() {
        folder.itemsInvalidated = false
        folder.isDragInProgress = false
        folder.itemAddedBackToSelfViaIcon = true
        folder.mContent = mock<FolderPagedView>()
        val dragObject = DragObject(context)
        dragObject.dragSource = mock<DragSource>()

        folder.onDragSessionStart(dragObject, DragOptions())

        verify(folder.mContent, times(0)).removeItem(folder.currentDragView)
        assertFalse(folder.itemsInvalidated)
        assertFalse(folder.isDragInProgress)
        assertTrue(folder.itemAddedBackToSelfViaIcon)
    }

    @Test
    fun verifyOnDragSessionEndThatWeCallCompleteDragExitAndSetDragInProgressFalse() {
        doNothing().whenever(folder).completeDragExit()
        folder.isExternalDrag = true
        folder.isDragInProgress = true

        folder.onDragSessionEnd()

        verify(folder, times(1)).completeDragExit()
        assertEquals(0, context.dragController.listeners.size)
        assertFalse(folder.isDragInProgress)
    }

    @Test
    fun verifyOnDragSessionEndThatWeDoNotCallCompleteDragExitAndSetDragInProgressFalse() {
        folder.isExternalDrag = false
        folder.isDragInProgress = true

        folder.onDragSessionEnd()

        verify(folder, times(0)).completeDragExit()
        assertEquals(0, context.dragController.listeners.size)
        assertFalse(folder.isDragInProgress)
    }

    @Test
    fun startEditingFolderNameShouldSetHintToEmptyAndShowLabelSuggestions() {
        doNothing().whenever(folder).showLabelSuggestions()
        folder.isEditingName = false
        folder.folderName = FolderNameEditText(context)
        folder.folderName.hint = "hello"

        folder.startEditingFolderName()

        verify(folder, times(1)).showLabelSuggestions()
        assertEquals("", folder.folderName.hint)
        assertTrue(folder.isEditingName)
    }

    @Test
    fun ensureWeSetTheTitleAndHintCorrectlyOnBackKeyWhenWeHaveANewTitle() {
        val expectedHint = null
        val expectedTitle = "hello"
        folder.isEditingName = true
        folder.folderName = spy(FolderNameEditText(context))
        folder.folderName.setText(expectedTitle)
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        folder.mInfo = spy(folderInfo)
        folder.mInfo.title = "world"
        folder.mFolderIcon = mock<FolderIcon>()

        folder.onBackKey()

        assertEquals(expectedTitle, folder.mInfo.title)
        verify(folder.mFolderIcon, times(1)).onTitleChanged(expectedTitle)
        assertEquals(expectedHint, folder.folderName.hint)
        assertFalse(folder.isEditingName)
        verify(folder.folderName, times(1)).clearFocus()
    }

    @Test
    fun ensureWeSetTheTitleAndHintCorrectlyOnBackKeyWhenWeDoNotHaveANewTitle() {
        val expectedHint = context.getString(R.string.folder_hint_text)
        val expectedTitle = ""
        folder.isEditingName = true
        folder.folderName = spy(FolderNameEditText(context))
        folder.folderName.setText(expectedTitle)
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        folder.mInfo = spy(folderInfo)
        folder.mInfo.title = "world"
        folder.mFolderIcon = mock<FolderIcon>()

        folder.onBackKey()

        assertEquals(expectedTitle, folder.mInfo.title)
        verify(folder.mFolderIcon, times(1)).onTitleChanged(expectedTitle)
        assertEquals(expectedHint, folder.folderName.hint)
        assertFalse(folder.isEditingName)
        verify(folder.folderName, times(1)).clearFocus()
    }

    @Test
    fun ensureOnEditorActionCallsDispatchBackKeyWhenActionIdIsIME_ACTION_DONE() {
        folder.folderName = mock<FolderNameEditText>()

        val result =
            folder.onEditorAction(mock<TextView>(), EditorInfo.IME_ACTION_DONE, mock<KeyEvent>())

        assertTrue(result)
        verify(folder.folderName, times(1)).dispatchBackKey()
    }

    @Test
    fun ensureOnEditorActionDoesNotCallDispatchBackKeyWhenActionIdIsNotIME_ACTION_DONE() {
        folder.folderName = mock<FolderNameEditText>()

        val result =
            folder.onEditorAction(mock<TextView>(), EditorInfo.IME_ACTION_NONE, mock<KeyEvent>())

        assertFalse(result)
        verify(folder.folderName, times(0)).dispatchBackKey()
    }

    @Test
    fun inCompleteDragExitWeCloseTheFolderWhenMIsOpen() {
        doNothing().whenever(folder).close(true)
        folder.setIsOpen(true)
        folder.rearrangeOnClose = false

        folder.completeDragExit()

        verify(folder, times(1)).close(true)
        assertTrue(folder.rearrangeOnClose)
    }

    @Test
    fun inCompleteDragExitWeWantToRearrangeOnCloseWhenItIsAnimating() {
        folder.setIsOpen(false)
        folder.rearrangeOnClose = false
        folder.state = STATE_ANIMATING

        folder.completeDragExit()

        verify(folder, times(0)).close(true)
        assertTrue(folder.rearrangeOnClose)
    }

    @Test
    fun inCompleteDragExitWeWantToCallRearrangeChildrenAndClearDragInfoWhenNotOpenAndNotAnimating() {
        doNothing().whenever(folder).rearrangeChildren()
        doNothing().whenever(folder).clearDragInfo()
        folder.setIsOpen(false)
        folder.rearrangeOnClose = false
        folder.state = STATE_CLOSED

        folder.completeDragExit()

        verify(folder, times(0)).close(true)
        assertFalse(folder.rearrangeOnClose)
        verify(folder, times(1)).rearrangeChildren()
        verify(folder, times(1)).clearDragInfo()
    }

    @Test
    fun clearDragInfoShouldSetCurrentDragViewToNullAndIsExternalDragToFalse() {
        folder.currentDragView = mock<DragView>()
        folder.isExternalDrag = true

        folder.clearDragInfo()

        assertNull(folder.currentDragView)
        assertFalse(folder.isExternalDrag)
    }

    @Test
    fun onDragExitShouldSetAlarmIfDragIsNotComplete() {
        folder.onExitAlarm = mock<Alarm>()
        val dragObject = mock<DragObject>()
        dragObject.dragComplete = false

        folder.onDragExit(dragObject)

        verify(folder.onExitAlarm, times(1)).setOnAlarmListener(folder.mOnExitAlarmListener)
        verify(folder.onExitAlarm, times(1)).setAlarm(ON_EXIT_CLOSE_DELAY.toLong())
    }

    @Test
    fun onDragExitShouldNotSetAlarmIfDragIsComplete() {
        folder.onExitAlarm = mock<Alarm>()
        val dragObject = mock<DragObject>()
        dragObject.dragComplete = true

        folder.onDragExit(dragObject)

        verify(folder.onExitAlarm, times(0)).setOnAlarmListener(folder.mOnExitAlarmListener)
        verify(folder.onExitAlarm, times(0)).setAlarm(ON_EXIT_CLOSE_DELAY.toLong())
    }

    @Test
    fun onDragExitShouldNotClearScrollHintIfAlreadySCROLL_NONE() {
        folder.onExitAlarm = mock<Alarm>()
        val dragObject = mock<DragObject>()
        folder.scrollHintDir = SCROLL_NONE
        folder.mContent = mock<FolderPagedView>()

        folder.onDragExit(dragObject)

        verify(folder.mContent, times(0)).clearScrollHint()
    }

    @Test
    fun onDragExitShouldClearScrollHintIfNotSCROLL_NONEAndThenSetScrollHintToScrollNone() {
        folder.onExitAlarm = mock<Alarm>()
        val dragObject = mock<DragObject>()
        folder.scrollHintDir = SCROLL_LEFT
        folder.mContent = mock<FolderPagedView>()

        folder.onDragExit(dragObject)

        verify(folder.mContent, times(1)).clearScrollHint()
        assertEquals(folder.scrollHintDir, SCROLL_NONE)
    }

    @Test
    fun onDragExitWeShouldCancelReorderPauseAndHintAlarms() {
        folder.onExitAlarm = mock<Alarm>()
        val dragObject = mock<DragObject>()
        folder.scrollHintDir = SCROLL_NONE
        folder.mContent = mock<FolderPagedView>()
        folder.reorderAlarm = mock<Alarm>()
        folder.onScrollHintAlarm = mock<Alarm>()
        folder.scrollPauseAlarm = mock<Alarm>()

        folder.onDragExit(dragObject)

        verify(folder.reorderAlarm, times(1)).cancelAlarm()
        verify(folder.onScrollHintAlarm, times(1)).cancelAlarm()
        verify(folder.scrollPauseAlarm, times(1)).cancelAlarm()
        assertEquals(folder.scrollHintDir, SCROLL_NONE)
    }

    @Test
    fun whenCallingPrepareAccessibilityDropWeShouldCancelPendingReorderAlarmAndCallOnAlarm() {
        folder.reorderAlarm = mock<Alarm>()
        folder.mReorderAlarmListener = mock<OnAlarmListener>()
        whenever(folder.reorderAlarm.alarmPending()).thenReturn(true)

        folder.prepareAccessibilityDrop()

        verify(folder.reorderAlarm, times(1)).cancelAlarm()
        verify(folder.mReorderAlarmListener, times(1)).onAlarm(folder.reorderAlarm)
    }

    @Test
    fun whenCallingPrepareAccessibilityDropWeShouldNotDoAnythingIfThereIsNoPendingAlarm() {
        folder.reorderAlarm = mock<Alarm>()
        folder.mReorderAlarmListener = mock<OnAlarmListener>()
        whenever(folder.reorderAlarm.alarmPending()).thenReturn(false)

        folder.prepareAccessibilityDrop()

        verify(folder.reorderAlarm, times(0)).cancelAlarm()
        verify(folder.mReorderAlarmListener, times(0)).onAlarm(folder.reorderAlarm)
    }

    @Test
    fun isDropEnabledShouldBeTrueAsLongAsStateIsNotSTATE_ANIMATING() {
        folder.state = STATE_CLOSED

        val isDropEnabled = folder.isDropEnabled

        assertTrue(isDropEnabled)
    }

    @Test
    fun isDropEnabledShouldBeFalseIfStateIsSTATE_ANIMATING() {
        folder.state = STATE_ANIMATING

        val isDropEnabled = folder.isDropEnabled

        assertFalse(isDropEnabled)
    }

    @Test
    fun getItemCountShouldReturnTheNumberOfItemsInTheFolder() {
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        folder.mInfo = folderInfo

        val itemCount = folder.itemCount

        assertEquals(itemCount, 2)
    }

    @Test
    fun hideItemShouldSetTheVisibilityOfTheCorrespondingItemInfoToInvisible() {
        val itemInfo = ItemInfo()
        val view = View(context)
        view.isVisible = true
        doReturn(view).whenever(folder).getViewForInfo(itemInfo)

        folder.hideItem(itemInfo)

        assertFalse(view.isVisible)
    }

    @Test
    fun showItemShouldSetTheVisibilityOfTheCorrespondingItemInfoToVisible() {
        val itemInfo = ItemInfo()
        val view = View(context)
        view.isVisible = false
        doReturn(view).whenever(folder).getViewForInfo(itemInfo)

        folder.showItem(itemInfo)

        assertTrue(view.isVisible)
    }

    @Test
    fun onDragEnterShouldCancelExitAlarmAndSetTheScrollAreaOffsetToDragRegionWidthDividedByTwoMinusXOffset() {
        folder.mPrevTargetRank = 1
        val dragObject = mock<DragObject>()
        val dragView = mock<DragView>()
        dragObject.dragView = dragView
        folder.onExitAlarm = mock<Alarm>()
        whenever(dragObject.dragView.getDragRegionWidth()).thenReturn(100)
        dragObject.xOffset = 20

        folder.onDragEnter(dragObject)

        verify(folder.onExitAlarm, times(1)).cancelAlarm()
        assertEquals(-1, folder.mPrevTargetRank)
        assertEquals(30, folder.scrollAreaOffset)
    }

    @Test
    fun acceptDropShouldReturnTrueWithTheCorrectItemTypeAsAParameter() {
        val dragObject = mock<DragObject>()
        val itemInfo = mock<ItemInfo>()
        itemInfo.itemType = ITEM_TYPE_APP_GROUP
        dragObject.dragInfo = itemInfo

        val result = folder.acceptDrop(dragObject)

        assertTrue(result)
    }

    @Test
    fun acceptDropShouldReturnFalseWithTheIncorrectItemTypeAsAParameter() {
        val dragObject = mock<DragObject>()
        val itemInfo = mock<ItemInfo>()
        itemInfo.itemType = ITEM_TYPE_APPWIDGET
        dragObject.dragInfo = itemInfo

        val result = folder.acceptDrop(dragObject)

        assertFalse(result)
    }

    @Test
    fun acceptDropShouldConditionallyAcceptSystemDragPayloads() {
        val item = SystemDragItemInfo()
        val dragObject = mock<DragObject>().apply { dragInfo = item }

        assertFalse(folder.acceptDrop(dragObject))

        item.payload = EmptyPayload
        assertFalse(folder.acceptDrop(dragObject))

        item.payload = mock<UriListPayload>()
        assertFalse(folder.acceptDrop(dragObject))

        item.payload = ItemInfoPayload(createItemInfo(ITEM_TYPE_FOLDER))
        assertFalse(folder.acceptDrop(dragObject))

        item.payload = ItemInfoPayload(createItemInfo(ITEM_TYPE_APPLICATION))
        assertTrue(folder.acceptDrop(dragObject))

        item.payload = ItemInfoPayload(createItemInfo(ITEM_TYPE_APP_GROUP))
        assertTrue(folder.acceptDrop(dragObject))

        item.payload = ItemInfoPayload(createItemInfo(ITEM_TYPE_DEEP_SHORTCUT))
        assertTrue(folder.acceptDrop(dragObject))
    }

    @Test
    fun rearrangeChildrenShouldReturnEarlyIfContentViewAreNotBound() {
        folder.mContent = mock<FolderPagedView>()
        folder.itemsInvalidated = false
        doReturn(false).whenever(folder.mContent).areViewsBound()

        folder.rearrangeChildren()

        verify(folder.mContent, times(0)).arrangeChildren(folder.iconsInReadingOrder)
        assertFalse(folder.itemsInvalidated)
    }

    @Test
    fun rearrangeChildrenShouldCallArrangeChildrenAndInvalidateItems() {
        folder.mContent = mock<FolderPagedView>()
        folder.itemsInvalidated = false
        doReturn(true).whenever(folder.mContent).areViewsBound()
        val iconsInReadingOrderList = ArrayList<View>()
        whenever(folder.iconsInReadingOrder).thenReturn(iconsInReadingOrderList)
        doNothing().whenever(folder.mContent).arrangeChildren(iconsInReadingOrderList)

        folder.rearrangeChildren()

        verify(folder.mContent, times(1)).arrangeChildren(folder.iconsInReadingOrder)
        assertTrue(folder.itemsInvalidated)
    }

    @Test
    fun getItemCountShouldReturnTheSizeOfInfoGetContentsSize() {
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        folder.mInfo = folderInfo

        val itemCount = folder.itemCount

        assertEquals(2, itemCount)
    }

    @Test
    fun replaceFolderWithFinalItemShouldSetMDestroyedToTrueIfWeReplaceFolderWithFinalItem() {
        val launcherDelegate = mock<LauncherDelegate>()
        folder.mLauncherDelegate = launcherDelegate
        whenever(folder.mLauncherDelegate.replaceFolderWithFinalItem(folder)).thenReturn(true)

        folder.replaceFolderWithFinalItem()

        assertTrue(folder.isDestroyed)
    }

    @Test
    fun replaceFolderWithFinalItemShouldSetMDestroyedToFalseIfWeDoNotReplaceFolderWithFinalItem() {
        val launcherDelegate = mock<LauncherDelegate>()
        folder.mLauncherDelegate = launcherDelegate
        whenever(folder.mLauncherDelegate.replaceFolderWithFinalItem(folder)).thenReturn(false)

        folder.replaceFolderWithFinalItem()

        assertFalse(folder.isDestroyed)
    }

    @Test
    fun getContentAreaHeightShouldReturnMaxContentAreaHeight() {
        folder.mContent = mock<FolderPagedView>()
        whenever(folder.mContent.desiredHeight).thenReturn(100)
        whenever(folder.maxContentAreaHeight).thenReturn(50)

        val height = folder.contentAreaHeight

        assertEquals(50, height)
    }

    @Test
    fun getContentAreaHeightShouldReturnDesiredHeight() {
        folder.mContent = mock<FolderPagedView>()
        whenever(folder.mContent.desiredHeight).thenReturn(50)
        whenever(folder.maxContentAreaHeight).thenReturn(100)

        val height = folder.contentAreaHeight

        assertEquals(50, height)
    }

    @Test
    fun getContentAreaHeightShouldReturnMIN_CONTENT_DIMEN() {
        folder.mContent = mock<FolderPagedView>()
        whenever(folder.mContent.desiredHeight).thenReturn(1)
        whenever(folder.maxContentAreaHeight).thenReturn(2)

        val height = folder.contentAreaHeight

        assertEquals(MIN_CONTENT_DIMEN, height)
    }

    @Test
    fun getContentAreaWidthShouldReturnDesiredWidth() {
        folder.mContent = mock<FolderPagedView>()
        whenever(folder.mContent.desiredWidth).thenReturn(50)

        val width = folder.contentAreaWidth

        assertEquals(50, width)
    }

    @Test
    fun getContentAreaWidthShouldReturnMIN_CONTENT_DIMEN() {
        folder.mContent = mock<FolderPagedView>()
        whenever(folder.mContent.desiredWidth).thenReturn(1)

        val width = folder.contentAreaWidth

        assertEquals(MIN_CONTENT_DIMEN, width)
    }

    @Test
    fun getFolderWidthShouldReturnPaddingLeftPlusPaddingRightPlusDesiredWidth() {
        folder.mContent = mock<FolderPagedView>()
        whenever(folder.mContent.desiredWidth).thenReturn(1)
        whenever(folder.paddingLeft).thenReturn(10)
        whenever(folder.paddingRight).thenReturn(10)

        val width = folder.folderWidth

        assertEquals(21, width)
    }

    @Test
    fun getFolderHeightWithNoParamsShouldReturnGetFolderHeight() {
        folder.mContent = mock<FolderPagedView>()
        whenever(folder.contentAreaHeight).thenReturn(100)
        whenever(folder.getFolderHeight(folder.contentAreaHeight)).thenReturn(120)

        val height = folder.folderHeight

        assertEquals(120, height)
    }

    @Test
    fun getFolderWidthWithContentAreaHeightShouldReturnPaddingTopPlusPaddingBottomPlusContentAreaHeightPlusFooterHeight() {
        folder.mContent = mock<FolderPagedView>()
        whenever(folder.footerHeight).thenReturn(100)
        whenever(folder.paddingTop).thenReturn(10)
        whenever(folder.paddingBottom).thenReturn(10)

        val height = folder.getFolderHeight(100)

        assertEquals(220, height)
    }

    @Test
    fun onRemoveShouldCallRemoveItemWithTheCorrectViews() {
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        val items = folderInfo.getContents().toTypedArray()
        folder.mInfo = folderInfo
        folder.mFolderIcon = mock<FolderIcon>()
        folder.mContent = mock<FolderPagedView>()
        val view1 = mock<View>()
        val view2 = mock<View>()
        doReturn(view1).whenever(folder).getViewForInfo(items[0])
        doReturn(view2).whenever(folder).getViewForInfo(items[1])
        doReturn(2).whenever(folder).itemCount

        folder.removeFolderContent(false, *items)

        verify(folder.mContent, times(1)).removeItem(view1)
        verify(folder.mContent, times(1)).removeItem(view2)
    }

    @Test
    fun onRemoveShouldSetMRearrangeOnCloseToTrueAndNotCallRearrangeChildrenIfAnimating() {
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        val items = folderInfo.getContents().toTypedArray()
        folder.mInfo = folderInfo
        folder.mFolderIcon = mock<FolderIcon>()
        folder.mContent = mock<FolderPagedView>()
        folder.state = STATE_ANIMATING
        val view1 = mock<View>()
        val view2 = mock<View>()
        doReturn(view1).whenever(folder).getViewForInfo(items[0])
        doReturn(view2).whenever(folder).getViewForInfo(items[1])
        doReturn(2).whenever(folder).itemCount

        folder.removeFolderContent(true, *items)

        assertTrue(folder.rearrangeOnClose)
        verify(folder, times(0)).rearrangeChildren()
    }

    @Test
    fun onRemoveShouldSetNotChangeMRearrangeOnCloseAndNotCallRearrangeChildrenIfNotAnimating() {
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        val items = folderInfo.getContents().toTypedArray()
        folder.mInfo = folderInfo
        folder.mFolderIcon = mock<FolderIcon>()
        folder.mContent = mock<FolderPagedView>()
        folder.state = STATE_CLOSED
        folder.rearrangeOnClose = false
        val view1 = mock<View>()
        val view2 = mock<View>()
        doReturn(view1).whenever(folder).getViewForInfo(items[0])
        doReturn(view2).whenever(folder).getViewForInfo(items[1])
        doReturn(2).whenever(folder).itemCount

        folder.removeFolderContent(false, *items)

        assertFalse(folder.rearrangeOnClose)
        verify(folder, times(1)).rearrangeChildren()
    }

    @Test
    fun onRemoveShouldCallCloseIfMIsOpenIsTrueAndItemCountIsLessThanOrEqualToOne() {
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        val items = folderInfo.getContents().toTypedArray()
        folder.mInfo = folderInfo
        folder.mFolderIcon = mock<FolderIcon>()
        folder.mContent = mock<FolderPagedView>()
        val view1 = mock<View>()
        val view2 = mock<View>()
        doReturn(view1).whenever(folder).getViewForInfo(items[0])
        doReturn(view2).whenever(folder).getViewForInfo(items[1])
        doReturn(1).whenever(folder).itemCount
        folder.setIsOpen(true)
        doNothing().whenever(folder).close(true)

        folder.removeFolderContent(false, *items)

        verify(folder, times(1)).close(true)
    }

    @Test
    fun onRemoveShouldCallReplaceFolderWithFinalItemIfMIsOpenIsFalseAndItemCountIsLessThanOrEqualToOne() {
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        val items = folderInfo.getContents().toTypedArray()
        folder.mInfo = folderInfo
        folder.mFolderIcon = mock<FolderIcon>()
        folder.mContent = mock<FolderPagedView>()
        val view1 = mock<View>()
        val view2 = mock<View>()
        doReturn(view1).whenever(folder).getViewForInfo(items[0])
        doReturn(view2).whenever(folder).getViewForInfo(items[1])
        doReturn(1).whenever(folder).itemCount
        folder.setIsOpen(false)

        folder.removeFolderContent(false, *items)

        verify(folder, times(1)).replaceFolderWithFinalItem()
    }

    @Test
    fun onTouchEventShouldDelegateToCustomEventsTouchHandler() {
        val mockCustomEventsTouchHandler = mock<CustomEventsTouchHandler>()
        folder.setCustomEventsTouchHandler(mockCustomEventsTouchHandler)

        val motionEvent = mock<MotionEvent>()
        whenever(mockCustomEventsTouchHandler.onDelegateTouchEvent(motionEvent)).thenReturn(true)

        val result = folder.onTouchEvent(motionEvent)

        assertTrue(result)
        verify(mockCustomEventsTouchHandler, times(1)).onDelegateTouchEvent(motionEvent)
    }

    @Test
    fun onDropShouldConditionallyRewriteDragInfoForSystemDragPayloads() {
        val dragInfo = SystemDragItemInfo()
        val dragOptions = mock<DragOptions>()
        val dragObject = mock<DragObject>()

        folder.mContent = mock<FolderPagedView> { on { rankOnCurrentPage(any()) } doReturn true }

        dragObject.dragInfo = dragInfo
        folder.onDrop(dragObject, dragOptions)
        assertEquals(dragInfo, dragObject.dragInfo)

        dragInfo.payload = EmptyPayload
        folder.onDrop(dragObject, dragOptions)
        assertEquals(dragInfo, dragObject.dragInfo)

        dragInfo.payload = mock<UriListPayload>()
        folder.onDrop(dragObject, dragOptions)
        assertEquals(dragInfo, dragObject.dragInfo)

        dragInfo.payload = ItemInfoPayload(itemInfo = mock())
        folder.onDrop(dragObject, dragOptions)
        assertEquals((dragInfo.payload as ItemInfoPayload).itemInfo, dragObject.dragInfo)
    }

    @Test
    fun getAccessibilityTargetShouldReturnMContentWhenFolderIsOpen() {
        folder.setIsOpen(true)
        val content = mock<FolderPagedView>()
        folder.mContent = content
        val expectedDesc = "Open Folder"
        whenever(content.accessibilityDescription).doReturn(expectedDesc)

        val targetPair = folder.accessibilityTarget

        assertNotNull(targetPair)
        assertEquals(content, targetPair.first)
        assertEquals(expectedDesc, targetPair.second)
    }

    @Test
    fun getAccessibilityTargetShouldReturnMFolderIconWhenFolderIsClosed() {
        folder.setIsOpen(false)
        val folderIcon = mock<FolderIcon>()
        folder.mFolderIcon = folderIcon

        val targetPair = folder.accessibilityTarget

        assertNotNull(targetPair)
        assertEquals(folderIcon, targetPair.first)
        val expectedStringRes =
            if (HomeScreenFilesUtils.isFeatureEnabled) {
                R.string.app_group_closed
            } else {
                R.string.folder_closed
            }
        assertEquals(folder.context.getString(expectedStringRes), targetPair.second)
    }

    @Test
    fun closeShouldRequestInputAndAccessibilityFocusOnFolderIcon() {
        // Mock FolderInfo to avoid NPE in closeComplete() -> getItemCount()
        val folderInfo = createFolderInCell(FolderPoint(Point(1, 0), TWO_ICON_FOLDER_TYPE), 0)
        folder.mInfo = folderInfo

        // Mock mContent to avoid NPE in closeComplete() -> mContent.unbindItems()
        val content = mock<FolderPagedView>()
        folder.mContent = content

        val folderIcon = mock<FolderIcon>()
        folder.mFolderIcon = folderIcon
        folder.setIsOpen(true)

        // Mock mBlurBackgroundHelper using reflection to avoid NPE in closeComplete()
        val blurField =
            com.android.launcher3.folder.Folder::class
                .java
                .getDeclaredField("mBlurBackgroundHelper")
        blurField.isAccessible = true
        blurField.set(
            folder,
            org.mockito.kotlin.mock<com.android.launcher3.util.BlurBackgroundHelper>(),
        )

        // Mock mFolderName and its text alpha property to avoid NPE in closeComplete()
        val mockFolderName = mock<BubbleTextView>()
        val mockTextAlpha = mock<MultiPropertyFactory<AnimatedFloat>.MultiProperty>()
        whenever(mockFolderName.getFloatingViewTextAlpha()).doReturn(mockTextAlpha)
        folderIcon.mFolderName = mockFolderName

        val mockContext = mock<Launcher>()
        whenever(folderIcon.context).doReturn(mockContext)
        whenever(folderIcon.requestFocus()).doReturn(true)

        folder.close(false)

        verify(folderIcon).visibility = View.VISIBLE
        verify(folderIcon).requestFocus()
        verify(folderIcon)
            .performAccessibilityAction(
                eq(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS),
                anyOrNull(),
            )
    }

    fun createFolderInCell(folderPoint: FolderPoint, paramScreenId: Int): FolderInfo =
        FolderInfo().apply {
            screenId = paramScreenId
            container = LauncherSettings.Favorites.CONTAINER_DESKTOP
            cellX = folderPoint.coord.x
            cellY = folderPoint.coord.y
            spanY = 1
            spanX = 1
            setOption(FolderInfo.FLAG_MULTI_PAGE_ANIMATION, true, null)
            for (i in 0 until folderPoint.numberIconsInside) {
                add(getDefaultWorkspaceItem(paramScreenId))
            }
        }

    private fun createItemInfo(itemType: Int) = mock<ItemInfo>().apply { this.itemType = itemType }

    private fun getDefaultWorkspaceItem(paramScreenId: Int): WorkspaceItemInfo =
        WorkspaceItemInfo(app()).apply {
            screenId = paramScreenId
            spanY = 1
            spanX = 1
            container = LauncherSettings.Favorites.CONTAINER_DESKTOP
        }

    companion object {
        const val TWO_ICON_FOLDER_TYPE = 'A'

        private var appComponentName =
            ComponentName("com.google.android.calculator", "com.android.calculator2.Calculator")
        private val myUser: UserHandle = Process.myUserHandle()

        private fun app() =
            AppInfo(
                appComponentName,
                "test icon",
                myUser,
                AppInfo.makeLaunchIntent(appComponentName),
            )
    }
}
