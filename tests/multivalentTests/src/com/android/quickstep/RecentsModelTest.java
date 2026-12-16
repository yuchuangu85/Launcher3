/*
 * Copyright (C) 2023 The Android Open Source Project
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

import static com.android.launcher3.Flags.FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR;
import static com.android.launcher3.util.Executors.IMMEDIATE_EXECUTOR;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.ActivityManager;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Rect;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.launcher3.Flags;
import com.android.launcher3.R;
import com.android.launcher3.icons.IconChangeTracker;
import com.android.launcher3.util.DaggerSingletonTracker;
import com.android.launcher3.util.Executors;
import com.android.launcher3.util.MutableListenableStream;
import com.android.launcher3.util.PackageUserKey;
import com.android.launcher3.util.SafeCloseable;
import com.android.quickstep.util.GroupTask;
import com.android.quickstep.util.SplitTask;
import com.android.systemui.shared.recents.model.Task;
import com.android.systemui.shared.system.TaskStackChangeListeners;
import com.android.wm.shell.recents.IRecentTasksListener;
import com.android.wm.shell.shared.split.SplitBounds;
import com.android.wm.shell.shared.split.SplitScreenConstants;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class RecentsModelTest {

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Mock
    private Context mContext;

    @Mock
    private TaskThumbnailCache mThumbnailCache;

    @Mock
    private RecentTasksList mTasksList;
    private RecentsModel.RecentTasksChangedListener mRegisteredTaskListListener = null;

    @Mock
    private TaskIconCache mIconCache;

    @Mock private IconChangeTracker mIconChangeTracker;

    private RecentsModel mRecentsModel;

    private RecentTasksList.TaskLoadResult mTaskResult;

    private Resources mResource;

    @Rule public MockitoRule mockitoRule = MockitoJUnit.rule();

    @Before
    public void setup() throws NoSuchFieldException {
        mTaskResult = getTaskResult();
        doAnswer(invocation-> {
            Consumer<ArrayList<GroupTask>> callback = invocation.getArgument(1);
            callback.accept(mTaskResult);
            return null;
        }).when(mTasksList).getTaskKeys(anyInt(), any());
        doAnswer(invocation -> {
            mRegisteredTaskListListener = invocation.getArgument(0);
            return null;
        }).when(mTasksList).setRecentTasksChangedListener(any());
        doAnswer(invocation -> {
            mRegisteredTaskListListener = null;
            return null;
        }).when(mTasksList).clearRecentTasksChangedListener();
        doAnswer(invocation -> {
            if (mRegisteredTaskListListener != null) {
                int updatedFlags = invocation.getArgument(0);
                mRegisteredTaskListListener.onRecentTasksChanged(updatedFlags);
            }
            return null;
        }).when(mTasksList).onRecentTasksChanged(anyInt());

        doReturn(new MutableListenableStream<PackageUserKey>())
                .when(mIconChangeTracker).getChanges();
        mRecentsModel = new RecentsModel(
                mContext,
                mTasksList,
                mIconCache,
                mThumbnailCache,
                mock(TaskStackChangeListeners.class),
                mock(DaggerSingletonTracker.class),
                Executors.UI_HELPER_EXECUTOR,
                mIconChangeTracker);

        mResource = mock(Resources.class);
        when(mResource.getInteger((R.integer.recentsThumbnailCacheSize))).thenReturn(3);
        when(mContext.getResources()).thenReturn(mResource);
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_TASKBAR_UI_THREAD)
    public void recentTaskListChangesNotiftListeners_enableFlag_taskbarUiThread() {
        List<Integer> changes = new ArrayList<>();
        SafeCloseable closeable = mRecentsModel.getTasksChanges().forEach(
                IMMEDIATE_EXECUTOR,
                (flags) -> {
                    changes.add(flags);
                    return null;
                });
        assertThat(changes).isEmpty();

        mTasksList.onRecentTasksChanged(IRecentTasksListener.FLAG_TASK_ORDER);
        assertThat(changes).containsExactly(IRecentTasksListener.FLAG_TASK_ORDER).inOrder();

        mTasksList.onRecentTasksChanged(IRecentTasksListener.FLAG_FOCUS);
        assertThat(changes).containsExactly(IRecentTasksListener.FLAG_TASK_ORDER,
                IRecentTasksListener.FLAG_FOCUS).inOrder();

        closeable.close();
        mTasksList.onRecentTasksChanged(IRecentTasksListener.FLAG_ROUNDED_CORNERS);
        assertThat(changes).containsExactly(IRecentTasksListener.FLAG_TASK_ORDER,
                IRecentTasksListener.FLAG_FOCUS).inOrder();
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_TASKBAR_UI_THREAD)
    public void recentTaskListChangesNotiftListeners_disableFlag_taskbarUiThread() {
        RecentsModel.RecentTasksChangedListener listener1 = mock(
                RecentsModel.RecentTasksChangedListener.class);
        RecentsModel.RecentTasksChangedListener listener2 = mock(
                RecentsModel.RecentTasksChangedListener.class);

        mRecentsModel.registerRecentTasksChangedListener(listener1);

        mTasksList.onRecentTasksChanged(IRecentTasksListener.FLAG_TASK_ORDER);
        verify(listener1, times(1)).onRecentTasksChanged(IRecentTasksListener.FLAG_TASK_ORDER);
        verify(listener2, times(0)).onRecentTasksChanged(anyInt());

        mRecentsModel.registerRecentTasksChangedListener(listener2);

        mTasksList.onRecentTasksChanged(IRecentTasksListener.FLAG_FOCUS);
        verify(listener1, times(1)).onRecentTasksChanged(IRecentTasksListener.FLAG_FOCUS);
        verify(listener2, times(1)).onRecentTasksChanged(IRecentTasksListener.FLAG_FOCUS);

        mRecentsModel.unregisterRecentTasksChangedListener(listener1);

        mTasksList.onRecentTasksChanged(IRecentTasksListener.FLAG_ROUNDED_CORNERS);
        verify(listener1, never()).onRecentTasksChanged(IRecentTasksListener.FLAG_ROUNDED_CORNERS);
        verify(listener2, times(1)).onRecentTasksChanged(IRecentTasksListener.FLAG_ROUNDED_CORNERS);

        mRecentsModel.unregisterRecentTasksChangedListener(listener2);

        mTasksList.onRecentTasksChanged(IRecentTasksListener.FLAG_TASK_ORDER);
        verify(listener1, times(2)).onRecentTasksChanged(anyInt());
        verify(listener2, times(2)).onRecentTasksChanged(anyInt());
    }

    @Test
    @EnableFlags(FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    public void onTaskDescriptionChanged_flagEnabled_notifiesRecentTasksChanged() {
        ActivityManager.RunningTaskInfo taskInfo = new ActivityManager.RunningTaskInfo();
        taskInfo.taskId = 123;
        mRecentsModel.onTaskDescriptionChanged(taskInfo);
        verify(mTasksList)
                .onRecentTasksChanged(IRecentTasksListener.FLAG_TASK_DESCRIPTION_CHANGED);
    }

    @Test
    @DisableFlags(FLAG_SHOW_TASK_DESCRIPTION_ICON_IN_TASKBAR)
    public void onTaskDescriptionChanged_flagDisabled_doesNotNotifyRecentTasksChanged() {
        ActivityManager.RunningTaskInfo taskInfo = new ActivityManager.RunningTaskInfo();
        taskInfo.taskId = 123;
        mRecentsModel.onTaskDescriptionChanged(taskInfo);
        verify(mTasksList, never()).onRecentTasksChanged(anyInt());
    }

    private RecentTasksList.TaskLoadResult getTaskResult() {
        RecentTasksList.TaskLoadResult allTasks = new RecentTasksList.TaskLoadResult(0, false, 1);
        ActivityManager.RecentTaskInfo taskInfo1 = new ActivityManager.RecentTaskInfo();
        Task.TaskKey taskKey1 = new Task.TaskKey(taskInfo1);
        Task task1 = Task.from(taskKey1, taskInfo1, false);

        ActivityManager.RecentTaskInfo taskInfo2 = new ActivityManager.RecentTaskInfo();
        Task.TaskKey taskKey2 = new Task.TaskKey(taskInfo2);
        Task task2 = Task.from(taskKey2, taskInfo2, false);

        allTasks.add(
                new SplitTask(task1, task2, new SplitBounds(
                        /* leftTopBounds = */ new Rect(),
                        /* rightBottomBounds = */ new Rect(),
                        /* leftTopTaskId = */ 1,
                        /* rightBottomTaskId = */ 2,
                        /* snapPosition = */ SplitScreenConstants.SNAP_TO_2_50_50)));
        return allTasks;
    }
}
