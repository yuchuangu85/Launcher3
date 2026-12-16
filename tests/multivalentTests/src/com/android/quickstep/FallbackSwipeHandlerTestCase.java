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

package com.android.quickstep;

import androidx.annotation.NonNull;
import androidx.test.filters.SmallTest;

import com.android.launcher3.statehandlers.DesktopVisibilityController;
import com.android.launcher3.util.LauncherMultivalentJUnit;
import com.android.quickstep.fallback.FallbackActivityRecentsView;
import com.android.quickstep.fallback.RecentsState;

import org.junit.runner.RunWith;
import org.mockito.Mock;

@SmallTest
@RunWith(LauncherMultivalentJUnit.class)
public class FallbackSwipeHandlerTestCase extends AbsSwipeUpHandlerTestCase<
        RecentsState,
        RecentsActivity,
        FallbackActivityRecentsView,
        FallbackSwipeHandler,
        FallbackActivityInterface> {

    @Mock private RecentsActivity mRecentsActivity;
    @Mock private FallbackActivityRecentsView mRecentsView;
    @Mock private DesktopVisibilityController mDesktopVisibilityController;

    @NonNull
    @Override
    protected FallbackSwipeHandler createSwipeHandlerInternal(boolean continuingLastGesture) {
        return new FallbackSwipeHandler(
                mContext,
                mTaskAnimationManager,
                mDeviceState,
                mRotationTouchHelper,
                mGestureState,
                continuingLastGesture,
                mInputConsumerController,
                mMSDLPlayerWrapper,
                mContext.getDisplayId(),
                mDesktopVisibilityController,
                mTaskViewUtils
        );
    }

    @NonNull
    @Override
    protected RecentsActivity getRecentsContainer() {
        return mRecentsActivity;
    }

    @NonNull
    @Override
    protected FallbackActivityRecentsView getRecentsView() {
        return mRecentsView;
    }

    @NonNull
    @Override
    protected RecentsState getBaseState() {
        return RecentsState.BG_LAUNCHER;
    }

    @NonNull
    @Override
    protected RecentsState[] getAllStates() {
        return RecentsState.values();
    }

    @NonNull
    @Override
    protected RecentsState getOverviewState() {
        return RecentsState.DEFAULT;
    }
}
