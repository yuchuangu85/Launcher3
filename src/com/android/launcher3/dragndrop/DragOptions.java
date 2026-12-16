/*
 * Copyright (C) 2016 The Android Open Source Project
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

package com.android.launcher3.dragndrop;

import android.graphics.Point;
import android.graphics.PointF;

import androidx.annotation.NonNull;

import com.android.launcher3.DropTarget;

/**
 * Set of options to control the drag and drop behavior.
 */
public class DragOptions {

    /** Whether or not an accessible drag operation is in progress. */
    public boolean isAccessibleDrag = false;

    /** Whether or not the drag operation is controlled by keyboard. */
    public boolean isKeyboardDrag = false;

    // TODO: All usages of DragOptions.isMouseDrag are intended to suppress popups during a
    //  drag and are not actually specific to mouse. Refactor isMouseDrag to showPopup to
    //  make this intent more explicit.
    /** Whether or not the drag operation is controlled by mouse. */
    public boolean isMouseDrag = false;

    /**
     * Specifies the start location for a simulated DnD (like system drag or accessibility drag),
     * null when using internal DnD
     */
    public Point simulatedDndStartPoint = null;

    /** Determines when a pre-drag should transition to a drag. By default, this is immediate. */
    public PreDragCondition preDragCondition = null;

    /**
     * A drag scale that scales the original drag view size when the preDragCondition is met (or
     * is ignored if preDragEndScale is 0).
     */
    public float preDragEndScale;

    /**
     * If true, the drag view will not be moved during pre-drag.
     */
    public boolean deferDragToPreDragEnd;

    /** Scale of the icons over the workspace icon size. */
    public float intrinsicIconScaleFactor = 1f;

    /** Whether or not the drag operation is controlled by the SystemDragController. */
    public boolean isSystemDrag = false;

    public boolean isFlingToDelete;

    /**
     * Extra shift relative to the touch point from there the dragView should originate.
     * When the drag starts, the dragView will be moved by this amount.
     */
    @NonNull
    public PointF startDragOffset = new PointF(0, 0);

    /** Returns true if the drag starts with an offset */
    public final boolean hasStartDragOffset() {
        return startDragOffset.x != 0f || startDragOffset.y != 0f;
    }

    /**
     * Specifies a condition that must be met before DragListener#onDragStart() is called.
     * By default, there is no condition and onDragStart() is called immediately following
     * DragController#startDrag().
     *
     * This condition can be overridden, and callbacks are provided for the following cases:
     * - The pre-drag starts, but onDragStart() is deferred (onPreDragStart()).
     * - The pre-drag ends before the condition is met (onPreDragEnd(false)).
     * - The actual drag starts when the condition is met (onPreDragEnd(true)).
     */
    public interface PreDragCondition {

        boolean shouldStartDrag(double distanceDragged);

        /**
         * The pre-drag has started, but onDragStart() is
         * deferred until shouldStartDrag() returns true.
         */
        void onPreDragStart(DropTarget.DragObject dragObject, DragOptions options);

        /**
         * The pre-drag has ended. This gets called at the same time as onDragStart()
         * if the condition is met, otherwise at the same time as onDragEnd().
         * @param dragStarted Whether the pre-drag ended because the actual drag started.
         *                    This will be true if the condition was met, otherwise false.
         */
        void onPreDragEnd(DropTarget.DragObject dragObject, boolean dragStarted);
    }
}
