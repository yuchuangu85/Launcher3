/*
 * Copyright (C) 2015 The Android Open Source Project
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
package com.android.launcher3;

import android.content.Context;
import android.graphics.Rect;
import android.text.Editable;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.Log;
import android.view.DragEvent;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import androidx.annotation.VisibleForTesting;

import com.android.launcher3.views.ActivityContext;

import java.util.HashSet;
import java.util.Set;


/**
 * The edit text that reports back when the back key has been pressed.
 * Note: AppCompatEditText doesn't fully support #displayCompletions and #onCommitCompletion
 */
public class ExtendedEditText extends EditText {
    private static final String TAG = "ExtendedEditText";

    private InputMethodManager mImm;

    private final Set<OnFocusChangeListener> mOnFocusChangeListeners = new HashSet<>();

    private boolean mForceDisableSuggestions = false;
    private boolean mAllowRequestFocusWithoutWindow = false;

    private boolean mHasActiveEditableInputConnection;
    private boolean mHasPendingShowKeyboardRequest;
    private final Runnable mRunShowKeyboardIfPending = this::showKeyboardIfPending;

    /**
     * Implemented by listeners of the back key.
     */
    public interface OnBackKeyListener {
        boolean onBackKey();
    }

    private OnBackKeyListener mBackKeyListener;

    public ExtendedEditText(Context context) {
        // ctor chaining breaks the touch handling
        super(context);
    }

    public ExtendedEditText(Context context, AttributeSet attrs) {
        // ctor chaining breaks the touch handling
        super(context, attrs);
    }

    public ExtendedEditText(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setOnBackKeyListener(OnBackKeyListener listener) {
        mBackKeyListener = listener;
    }

    @Override
    public boolean onKeyPreIme(int keyCode, KeyEvent event) {
        // If this is a back key, propagate the key back to the listener
        if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP
                && mBackKeyListener != null) {
            return mBackKeyListener.onBackKey();
        }
        return super.onKeyPreIme(keyCode, event);
    }

    @Override
    public boolean onDragEvent(DragEvent event) {
        // We don't want this view to interfere with Launcher's own drag and drop.
        return false;
    }

    /**
     * Shows the soft input method.
     * If the InputMethodManager is not yet active for this view, the show request is deferred
     * until the input connection is established.
     */
    public void showKeyboard() {
        if (!requestFocusExplicitly()) {
            return;
        }

        InputMethodManager imm = getInputMethodManager();
        if (imm != null && imm.isActive(this) && mHasActiveEditableInputConnection) {
            clearPendingShowKeyboardRequests();
            showKeyboardInternal();
        } else {
            mHasPendingShowKeyboardRequest = true;
        }
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo editorInfo) {
        InputConnection ic = super.onCreateInputConnection(editorInfo);
        return handleCreateInputConnection(ic);
    }

    @VisibleForTesting
    InputConnection handleCreateInputConnection(InputConnection ic) {
        Log.d(TAG, "handleCreateInputConnection: ic=" + ic
                + ", mHasPendingShowKeyboardRequest=" + mHasPendingShowKeyboardRequest);
        if (ic == null) {
            resetConnectionState();
            return null;
        }

        mHasActiveEditableInputConnection = true;
        if (mHasPendingShowKeyboardRequest) {
            Log.d(TAG, "handleCreateInputConnection: posting pending show runnable");
            removeCallbacks(mRunShowKeyboardIfPending);
            post(mRunShowKeyboardIfPending);
        }
        return ic;
    }

    private void showKeyboardIfPending() {
        if (mHasPendingShowKeyboardRequest) {
            showKeyboardInternal();
            mHasPendingShowKeyboardRequest = false;
        }
    }

    /**
     * Explicitly requests focus without necessarily requesting to show the keyboard.
     * This bypasses the window focus check to ensure the EditorInfo is updated before IME is shown.
     */
    public boolean requestFocusExplicitly() {
        mAllowRequestFocusWithoutWindow = true;
        try {
            return requestFocus();
        } finally {
            mAllowRequestFocusWithoutWindow = false;
        }
    }

    /**
     * Requests the framework to show the keyboard in order to ensure that an already registered
     * controlled keyboard animation is triggered correctly.
     * Must NEVER be called in any other case than to trigger a pre-registered controlled animation.
     */
    public void requestShowKeyboardForControlledAnimation() {
        // We don't log the keyboard state, as that must happen only after the controlled animation
        // has completed.
        // We must request focus explicitly to ensure the system starts binding the new
        // input connection, which will replace any existing dummy connection from other windows.
        // The show request is posted to the next handler cycle to ensure it runs after the
        // asynchronous connection binding has been initiated, avoiding race conditions.
        requestFocusExplicitly();
        InputMethodManager imm = getInputMethodManager();
        boolean isActive = imm != null && imm.isActive(this);
        Log.d(TAG, "requestShowKeyboardForControlledAnimation: isActive=" + isActive
                + ", mHasActiveEditableInputConnection=" + mHasActiveEditableInputConnection);
        if (isActive && mHasActiveEditableInputConnection) {
            Log.d(TAG, "requestShowKeyboardForControlledAnimation: posting show request");
            clearPendingShowKeyboardRequests();
            post(this::showKeyboardInternal);
        } else {
            Log.d(TAG, "requestShowKeyboardForControlledAnimation: deferring show request");
            mHasPendingShowKeyboardRequest = true;
        }
    }

    @Override
    public boolean requestFocus(int direction, Rect previouslyFocusedRect) {
        if (!isFocused() && !hasWindowFocus() && !mAllowRequestFocusWithoutWindow) {
            return false;
        }
        return super.requestFocus(direction, previouslyFocusedRect);
    }

    public void hideKeyboard() {
        hideKeyboard(/* clearFocus= */ true);
    }

    public void hideKeyboard(boolean clearFocus) {
        clearPendingShowKeyboardRequests();
        ActivityContext.lookupContext(getContext()).hideKeyboard();
        if (clearFocus) {
            clearFocus();
        }
    }

    private boolean showKeyboardInternal() {
        boolean result = false;
        InputMethodManager imm = getInputMethodManager();
        if (imm != null) {
            result = imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT);
        } else {
            Log.w(TAG, "Failed to retrieve InputMethodManager from the system.");
        }
        return result;
    }

    public void dispatchBackKey() {
        hideKeyboard();
        if (mBackKeyListener != null) {
            mBackKeyListener.onBackKey();
        }
    }

    /**
     * Set to true when you want isSuggestionsEnabled to return false.
     * Use this to disable the red underlines that appear under typos when suggestions is enabled.
     */
    public void forceDisableSuggestions(boolean forceDisableSuggestions) {
        mForceDisableSuggestions = forceDisableSuggestions;
    }

    @Override
    public boolean isSuggestionsEnabled() {
        return !mForceDisableSuggestions && super.isSuggestionsEnabled();
    }

    public void reset() {
        if (!TextUtils.isEmpty(getText())) {
            setText("");
        }
    }

    @Override
    public void setText(CharSequence text, BufferType type) {
        super.setText(text, type);
        // With hardware keyboard, there is a possibility that the user types before edit
        // text is visible during the transition.
        // So move the cursor to the end of the text.
        setSelection(getText().length());
    }

    /**
     * This method should be preferred to {@link #setOnFocusChangeListener(OnFocusChangeListener)},
     * as it allows for multiple listeners from different sources.
     */
    public void addOnFocusChangeListener(OnFocusChangeListener listener) {
        mOnFocusChangeListeners.add(listener);
    }

    /**
     * Replaces current text with new text and moves cursor to the end.
     */
    public void replace(CharSequence newText) {
        Editable text = getText();
        if (text == null) {
            return;
        }
        text.replace(0, text.length(), newText);
        setSelection(text.length());
    }

    /**
     * Removes the given listener from the set of registered focus listeners, or does nothing if it
     * wasn't registered in the first place.
     */
    public void removeOnFocusChangeListener(OnFocusChangeListener listener) {
        mOnFocusChangeListeners.remove(listener);
    }

    private void clearPendingShowKeyboardRequests() {
        mHasPendingShowKeyboardRequest = false;
        removeCallbacks(mRunShowKeyboardIfPending);
    }

    private void resetConnectionState() {
        Log.d(TAG, "resetConnectionState");
        mHasActiveEditableInputConnection = false;
    }

    private void resetConnectionAndPendingStates() {
        Log.d(TAG, "resetConnectionAndPendingStates");
        resetConnectionState();
        clearPendingShowKeyboardRequests();
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, Rect previouslyFocusedRect) {
        Log.d(TAG, "onFocusChanged: focused=" + focused);
        super.onFocusChanged(focused, direction, previouslyFocusedRect);
        if (!focused) {
            resetConnectionAndPendingStates();
        }
        for (OnFocusChangeListener listener : mOnFocusChangeListeners) {
            listener.onFocusChange(this, focused);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        Log.d(TAG, "onDetachedFromWindow");
        super.onDetachedFromWindow();
        resetConnectionAndPendingStates();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        Log.d(TAG, "onWindowFocusChanged: hasWindowFocus=" + hasWindowFocus);
        super.onWindowFocusChanged(hasWindowFocus);
        if (!hasWindowFocus) {
            resetConnectionAndPendingStates();
        }
    }

    /**
     * Save the input, suggestion, hint states when it's on focus, and set to unfocused states.
     */
    public void saveFocusedStateAndUpdateToUnfocusedState() {}

    /**
     * Restore to the previous saved focused state.
     */
    public void restoreToFocusedState() {}

    private InputMethodManager getInputMethodManager() {
        if (mImm == null) {
            mImm = getContext().getSystemService(InputMethodManager.class);
        }
        return mImm;
    }

    /** Sets a mock InputMethodManager for testing. */
    @VisibleForTesting
    void setMockInputMethodManager(InputMethodManager imm) {
        mImm = imm;
    }
}
