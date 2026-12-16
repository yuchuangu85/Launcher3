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

import android.content.ClipDescription
import android.content.ContentResolver.SCHEME_CONTENT
import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.net.Uri
import android.util.Log
import android.view.DragEvent
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.makeMeasureSpec
import android.view.ViewGroup
import android.widget.ImageView
import androidx.lifecycle.Lifecycle
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FILE_SYSTEM_FILE
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_SYSTEM_DRAG
import com.android.launcher3.dragndrop.SystemDragItemInfo.EmptyPayload
import com.android.launcher3.dragndrop.SystemDragItemInfo.ItemInfoPayload
import com.android.launcher3.dragndrop.SystemDragItemInfo.Payload
import com.android.launcher3.dragndrop.SystemDragItemInfo.UriListPayload
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.util.ApiWrapper
import com.android.launcher3.util.ObjectWrapper
import com.android.launcher3.views.ActivityContext
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/**
 * Listener for a single system-level drag-and-drop sequence.
 *
 * @param context The context associated with the sequence.
 * @param apiWrapper The wrapper used to access system APIs.
 * @param idp The invariant device profile used to generate drag images.
 * @param imageViewFactory The factory used to create image views.
 * @param params The parameters used for the sequence.
 */
class SystemDragListener
@AssistedInject
constructor(
    context: ActivityContext,
    private val apiWrapper: ApiWrapper,
    private val idp: InvariantDeviceProfile,
    @Assisted private val imageViewFactory: (Context) -> ImageView,
    @Assisted private var params: SystemDragParams?,
) :
    BaseItemDragListener<ActivityContext>(
        /*previewRect=*/ Rect(),
        /*previewBitmapWidth=*/ 0,
        /*previewViewWidth*/ 0,
    ),
    DragController.DragSessionListener {

    private var cleanupCallback: Runnable? = null
    private var dragImage: ImageView? = null
    private var dragView: DragView? = null

    /** Callback for custom canceled drag animation. */
    private var onDragEndedCallback: ((DragEvent, DragView?) -> Unit)? = null

    fun setDragEndedCallback(callback: ((DragEvent, DragView?) -> Unit)?) {
        onDragEndedCallback = callback
    }

    init {
        val closeAllOpenViews = params?.closeAllOpenViews ?: true
        val isStarted = context.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        initInternal(context, isStarted, closeAllOpenViews)
        context.dragController.addDragSessionListener(this)
    }

    /**
     * NOTE: This wildcard mime type will cause the listener to handle a system-level drag-and-drop
     * sequence for any {@link ClipData}, even if its payload will be rejected on drop. This is
     * necessary because {@link ClipData} is not exposed until {@link DragEvent.ACTION_DROP}, so
     * there is no app-agnostic way of determining payload acceptability during {@link
     * DragEvent.ACTION_DRAG_STARTED}.
     *
     * @see https://developer.android.com/reference/android/view/DragEvent
     */
    override fun getMimeType(): String = "*/*"

    /**
     * Sets a callback to be run when the listener is cleaned up.
     *
     * @param callback The callback to be run.
     */
    fun setCleanupCallback(callback: Runnable?) {
        cleanupCallback = callback
    }

    /**
     * Starts a system-level drag-and-drop sequence.
     *
     * @param screenPos The start position for the sequence.
     * @return The drag view for the sequence if started successfully.
     */
    fun startDrag(screenPos: Point): DragView? = params?.run {
        startDrag(
            /*previewRect=*/ Rect(),
            /*previewBitmapWidth=*/ 0,
            /*previewViewWidth=*/ 0,
            screenPos,
            dragOptions,
        )
        dragView
    }

    override fun onDrag(event: DragEvent): Boolean {
        val systemDragItemInfo = params?.dragInfo as? SystemDragItemInfo

        systemDragItemInfo?.run {
            // NOTE: Clip description is immutable.
            clipDescription = clipDescription ?: event.clipDescription

            // NOTE: Meta state may be updated multiple times over the course of a single
            // drag-and-drop operation, so always ensure we have cached the most recent value.
            metaState = apiWrapper.getMetaState(event)
        }

        when (event.action) {
            // NOTE: When drag started is received [params] may not yet have been initialized so it
            // may be necessary to initialize [itemTypeHint] on the first drag update.
            DragEvent.ACTION_DRAG_STARTED,
            DragEvent.ACTION_DRAG_ENTERED,
            DragEvent.ACTION_DRAG_LOCATION ->
                systemDragItemInfo?.apply {
                    itemTypeHint = itemTypeHint ?: event.clipDescription.toItemTypeHint()
                }

            DragEvent.ACTION_DRAG_ENDED -> {
                onDragEndedCallback?.invoke(event, dragView)
            }

            DragEvent.ACTION_DROP -> {
                systemDragItemInfo?.apply {
                    payload =
                        extractPayload(event).also { payload ->
                            itemTypeHint = payload.toItemTypeHint()
                            dragImage?.apply {
                                // Use the icon from the dropped item as the drag image if possible.
                                // Launcher will animate this drag image into its final position.
                                val context = mContext.asContext()
                                val item = (payload as? ItemInfoPayload)?.itemInfo
                                val icon = (item as? ItemInfoWithIcon)?.newIcon(context)
                                icon?.run(::setImageDrawable)
                            }
                        }
                }
                // NOTE: The system-provided drag image will be hidden so make the launcher-provided
                // drag image opaque. This allows the launcher to animate its own drag image back to
                // its final position.
                dragImage?.alpha = 1.0f
            }
        }

        return super.onDrag(event)
    }

    override fun onDragSessionEnd() {
        mContext.dragController.removeDragSessionListener(this)
        postCleanup()
    }

    override fun startDrag(
        previewRect: Rect,
        previewBitmapWidth: Int,
        previewViewWidth: Int,
        screenPos: Point,
        options: DragOptions,
    ) {
        if (dragView != null) {
            return
        }

        mContext.dragController?.run {
            val params =
                this@SystemDragListener.params
                    ?: createDragImage()
                        .let { dragImage ->
                            SystemDragParams(
                                clipData = null,
                                extraDragFlags = 0,
                                closeAllOpenViews = true,
                                dragImage = dragImage,
                                dragInfo = SystemDragItemInfo(),
                                dragLayerX = screenPos.x - (dragImage.intrinsicWidth / 2),
                                dragLayerY = screenPos.y - (dragImage.intrinsicHeight / 2),
                                dragOptions = options,
                                dragRegion = Rect(),
                                dragSource = this@SystemDragListener,
                                dragViewScaleOnDrop = 1.0f,
                                draggableView = DraggableView.ofType(DraggableView.DRAGGABLE_ICON),
                                initialDragViewScale = 1.0f,
                            )
                        }
                        .also { params -> this@SystemDragListener.params = params }

            params.dragOptions.apply {
                isSystemDrag = true
                simulatedDndStartPoint = screenPos
            }

            // NOTE: The launcher-provided drag image is initially transparent so as not to clash
            // with the system-provided drag image, the latter being preferred since it paints at a
            // higher z-index than other application windows. The launcher-provided drag image will
            // be made opaque after the system-provided drag image is hidden on drag end. This
            // allows the launcher to animate its own drag image back to its final position.
            dragImage =
                imageViewFactory.invoke(mContext.asContext()).apply {
                    val h = params.dragImage.intrinsicHeight
                    val w = params.dragImage.intrinsicWidth
                    alpha = 0.0f
                    layoutParams = ViewGroup.LayoutParams(w, h)
                    setImageDrawable(params.dragImage)
                    measure(makeMeasureSpec(w, EXACTLY), makeMeasureSpec(h, EXACTLY))
                }

            dragView =
                startDrag(
                    dragImage,
                    params.draggableView,
                    params.dragLayerX,
                    params.dragLayerY,
                    params.dragSource,
                    params.dragInfo,
                    params.dragRegion,
                    params.initialDragViewScale,
                    params.dragViewScaleOnDrop,
                    params.dragOptions,
                )
        }
    }

    override fun postCleanup() {
        super.postCleanup()
        cleanupCallback?.run()
    }

    private fun createDragImage(): Drawable =
        object : DrawableWrapper(BitmapInfo.LOW_RES_INFO.newIcon(mContext.asContext())) {
            override fun getIntrinsicHeight(): Int = idp.iconBitmapSize

            override fun getIntrinsicWidth(): Int = idp.iconBitmapSize
        }

    private fun extractPayload(event: DragEvent): Payload =
        runCatching {
                val clipData = event.clipData
                val uriList = mutableListOf<Uri>()

                for (i in 0 until clipData.itemCount) {
                    val item = clipData.getItemAt(i) ?: continue
                    when {
                        item.uri != null -> uriList.add(item.uri)
                        item.intent != null -> {
                            item.intent
                                .getBundleExtra(EXTRA_WRAPPED_ITEM_INFO)
                                ?.getBinder(EXTRA_WRAPPED_ITEM_INFO)
                                ?.let { ObjectWrapper.unwrap<ItemInfo>(it) }
                                ?.let { ItemInfoPayload(it) }
                                ?.run {
                                    return@runCatching this
                                }
                        }
                    }
                }

                if (uriList.isEmpty()) {
                    return@runCatching EmptyPayload
                }

                val permissions = mContext.requestDragAndDropPermissions(event)
                return@runCatching UriListPayload(permissions, uriList.distinct())
            }
            .getOrElse {
                Log.e(TAG, "Unable to extract payload", it)
                EmptyPayload
            }

    // NOTE: Files are represented as content URIs.
    private fun ClipDescription?.toItemTypeHint(): Int {
        val itemType = getTypeForItem(this)
        return when {
            itemType != null -> itemType
            apiWrapper.hasContentUri(this) == true -> ITEM_TYPE_FILE_SYSTEM_FILE
            else -> ITEM_TYPE_SYSTEM_DRAG
        }
    }

    // NOTE: Files are represented as content URIs.
    private fun Payload.toItemTypeHint(): Int =
        when (this) {
            is EmptyPayload -> ITEM_TYPE_SYSTEM_DRAG
            is ItemInfoPayload -> itemInfo.itemType
            is UriListPayload -> {
                if (uriList?.any { it.scheme == SCHEME_CONTENT } == true) ITEM_TYPE_FILE_SYSTEM_FILE
                else ITEM_TYPE_SYSTEM_DRAG
            }
        }

    companion object {
        private const val TAG = "SystemDragListener"
    }

    @AssistedFactory
    interface Factory {
        fun create(
            imageViewFactory: (Context) -> ImageView,
            params: SystemDragParams?,
        ): SystemDragListener
    }
}
