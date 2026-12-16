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

package com.android.launcher3.util;

import static com.android.launcher3.Flags.useMultisensoryManagerFeedback;

import android.content.Context;
import android.os.Build;
import android.os.Vibrator;
import android.os.multisensory.MultisensoryManager;

import androidx.annotation.Nullable;

import com.android.launcher3.dagger.ApplicationContext;
import com.android.launcher3.dagger.LauncherAppSingleton;
import com.android.launcher3.dagger.LauncherBaseAppComponent;
import com.android.launcher3.logging.DumpManager;

import com.google.android.msdl.data.model.MSDLToken;
import com.google.android.msdl.domain.InteractionProperties;
import com.google.android.msdl.domain.MSDLPlayer;
import com.google.android.msdl.logging.MSDLEvent;

import java.io.PrintWriter;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import javax.inject.Inject;

/**
 * Wrapper around {@link com.google.android.msdl.domain.MSDLPlayer} to perform MSDL feedback.
 */
@LauncherAppSingleton
public class MSDLPlayerWrapper {

    public static final DaggerSingletonObject<MSDLPlayerWrapper> INSTANCE =
            new DaggerSingletonObject<>(LauncherBaseAppComponent::getMSDLPlayerWrapper);

    /** Internal player */
    private final MSDLPlayer mMSDLPlayer;

    @Inject
    public MSDLPlayerWrapper(@ApplicationContext Context context,
            DumpManager dumpManager, DaggerSingletonTracker lifeCycle) {
        Vibrator vibrator = context.getSystemService(Vibrator.class);
        Executor executor = Executors.newSingleThreadExecutor();
        if (android.os.multisensory.Flags.enableMultisensoryFeedback()
                && useMultisensoryManagerFeedback()
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            MultisensoryManager multisensoryManager =
                    context.getSystemService(MultisensoryManager.class);
            if (multisensoryManager != null) {
                mMSDLPlayer =
                        MSDLPlayer.Companion.createDelegatePlayer(
                                multisensoryManager, vibrator, executor);
            } else {
                mMSDLPlayer =
                        MSDLPlayer.Companion.createPlayer(
                                vibrator, executor, null /* useHapticFeedbackForToken */);
            }
        } else {
            mMSDLPlayer =
                    MSDLPlayer.Companion.createPlayer(
                            vibrator, executor, null /* useHapticFeedbackForToken */);
        }
        lifeCycle.addCloseable(dumpManager.register(this::dump));
    }

    /** Perform MSDL feedback for a token with interaction properties */
    public void playToken(MSDLToken token, InteractionProperties properties) {
        mMSDLPlayer.playToken(token, properties);
    }

    /** Perform MSDL feedback for a token without properties */
    public void playToken(MSDLToken token) {
        mMSDLPlayer.playToken(token, null);
    }

    public List<MSDLEvent> getHistory() {
        return mMSDLPlayer.getHistory();
    }

    /** Print the latest history of MSDL tokens played */
    private void dump(String prefix, PrintWriter writer, @Nullable String[] args) {
        writer.println(prefix + mMSDLPlayer.toString());
        writer.println(prefix + "MSDLPlayerWrapper history of latest events:");
        List<MSDLEvent> events = getHistory();
        for (MSDLEvent event: events) {
            writer.println(prefix + "\t" + event);
        }
    }
}
