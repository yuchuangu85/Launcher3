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

package com.android.launcher3.popup;

import android.graphics.Point;
import android.graphics.PointF;
import android.view.MotionEvent;
import android.view.View;

import com.android.launcher3.dragndrop.DragOptions;
import com.android.launcher3.shortcuts.DeepShortcutView;
import com.android.launcher3.taskbar.BaseTaskbarContext;

public class TaskbarPopupItemDragHandler implements PopupItemDragHandler {

    protected final Point mIconLastTouchPos = new Point();
    private final BaseTaskbarContext mContext;
    private boolean mIsMouseDrag;

    public TaskbarPopupItemDragHandler(BaseTaskbarContext context) {
        mContext = context;
    }

    @Override
    public boolean onTouch(View view, MotionEvent ev) {
        // Touched a shortcut, update where it was touched so we can drag from there on
        // long click.
        switch (ev.getAction()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                mIconLastTouchPos.set((int) ev.getX(), (int) ev.getY());
                mIsMouseDrag = ev.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE;
                break;
        }
        return false;
    }

    @Override
    public boolean onLongClick(View v) {
        // Return early if not the correct view
        if (!(v.getParent() instanceof DeepShortcutView sv)) return false;
        sv.setWillDrawIcon(false);

        // Move the icon to align with the center-top of the touch point
        PointF iconShift = new PointF();
        iconShift.x = mIconLastTouchPos.x - sv.getIconCenter().x;
        iconShift.y = mIconLastTouchPos.y
                - mContext.getDeviceProfile()
                .getTaskbarProfile()
                .getIconSize();

        DragOptions dragOptions = new DragOptions();
        dragOptions.isMouseDrag = mIsMouseDrag;
        dragOptions.startDragOffset = iconShift;
        mContext.getDragController().startDragOnLongClick(sv, null, dragOptions);
        return false;
    }
}
