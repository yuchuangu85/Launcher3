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

package com.android.launcher3.keyboard;

import android.graphics.Rect;
import android.view.View;

import androidx.annotation.Nullable;

import com.android.launcher3.PagedView;
import com.android.launcher3.statemanager.StatefulContainer;
import com.android.launcher3.util.SafeCloseable;
import com.android.launcher3.views.ActivityContext;

/**
 * {@link FocusIndicatorHelper} for a generic view group.
 */
public class ViewGroupFocusHelper extends FocusIndicatorHelper {

    private final View mContainer;
    private static final Rect sTempRect = new Rect();
    private @Nullable SafeCloseable mStatefulContainerTransitionSubscription;

    public ViewGroupFocusHelper(View container) {
        super(container);
        mContainer = container;

        mContainer.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) { }

            @Override
            public void onViewDetachedFromWindow(View v) {
                unsubscribeFromStateTransitions();
            }
        });
    }

    private void subscribeToStateTransitions() {
        if (mStatefulContainerTransitionSubscription != null) {
            return;
        }
        ActivityContext ac = ActivityContext.lookupContextNoThrow(mContainer.getContext());
        if (ac instanceof StatefulContainer<?> sc) {
            mStatefulContainerTransitionSubscription = sc.getStateManager().getIsInTransitionRef()
                    .forEach(ac.getUiExecutor(), inTransition -> {
                        if (!inTransition) {
                            unsubscribeFromStateTransitions();
                            invalidateDirty();
                        }
                        return null;
                    });
        }
    }

    private void unsubscribeFromStateTransitions() {
        if (mStatefulContainerTransitionSubscription != null) {
            mStatefulContainerTransitionSubscription.close();
            mStatefulContainerTransitionSubscription = null;
        }
    }

    @Override
    protected boolean shouldDraw(View item) {
        if (!super.shouldDraw(item)) {
            return false;
        }

        if (!item.hasWindowFocus()) {
            return false;
        }

        if (isInStateTransition()) {
            // Register a transition listener only when a draw request is rejected because the
            // container is currently in a state transition. When the transition completes, the
            // listener invalidates dirty bounds and unsubscribes.
            subscribeToStateTransitions();
            return false;
        }

        return !isInPageTransition(item);
    }

    private boolean isInPageTransition(View view) {
        if (view == null || !(view.getParent() instanceof View)) {
            return false;
        }
        boolean isInTransition = false;
        if (view instanceof PagedView) {
            isInTransition = ((PagedView<?>) view).isPageInTransition();
        }
        return isInTransition || isInPageTransition((View) view.getParent());
    }

    private boolean isInStateTransition() {
        ActivityContext ac = ActivityContext.lookupContextNoThrow(mContainer.getContext());
        if (ac instanceof StatefulContainer<?> sc) {
            return Boolean.TRUE.equals(sc.getStateManager().getIsInTransitionRef().getValue());
        }
        return false;
    }

    @Override
    public void viewToRect(View v, Rect outRect) {
        // Using FocusedRect here allows views to provide their custom rect for drawing outline,
        // e.g. making the Rect bigger than the content to leave some padding between view and
        // outline
        v.getFocusedRect(sTempRect);
        // Subtract scroll because getFocusedRect() is relative to the scrolled content.
        outRect.left = sTempRect.left - v.getScrollX();
        outRect.top = sTempRect.top - v.getScrollY();

        computeLocationRelativeToContainer(v, outRect);

        // If a view is scaled, its position will also shift accordingly. For optimization, only
        // consider this for the last node.
        outRect.left = (int) (outRect.left + (1 - v.getScaleX()) * sTempRect.width() / 2);
        outRect.top = (int) (outRect.top + (1 - v.getScaleY()) * sTempRect.height() / 2);

        outRect.right = outRect.left + (int) (v.getScaleX() * sTempRect.width());
        outRect.bottom = outRect.top + (int) (v.getScaleY() * sTempRect.height());
    }

    private void computeLocationRelativeToContainer(View child, Rect outRect) {
        if (child == null) {
            return;
        }

        outRect.left += child.getX();
        outRect.top += child.getY();

        if (child.getParent() == null || !(child.getParent() instanceof View)) {
            return;
        }

        View parent = (View) child.getParent();
        if (parent != mContainer) {
            if (parent instanceof PagedView) {
                PagedView page = (PagedView) parent;
                outRect.left -= page.getScrollForPage(page.indexOfChild(child));
            } else {
                // Subtract parent scroll because parent's scroll shifts the
                // visual position of its children.
                outRect.left -= parent.getScrollX();
                outRect.top -= parent.getScrollY();
            }

            computeLocationRelativeToContainer(parent, outRect);
        }
    }
}
