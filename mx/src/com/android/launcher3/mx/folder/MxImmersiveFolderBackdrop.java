package com.android.launcher3.mx.folder;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;

import com.android.launcher3.Utilities;
import com.android.launcher3.views.BaseDragLayer;

/** Visual-only backdrop, drawn below the folder and above the workspace. */
public final class MxImmersiveFolderBackdrop extends View {
    private static final float DIM_ALPHA = 0.44f;
    private static final int FADE_DURATION_MS = 200;

    public MxImmersiveFolderBackdrop(Context context) {
        super(context);
        setBackgroundColor(Color.BLACK);
        setAlpha(0f);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void attach(BaseDragLayer<?> parent, View folder) {
        BaseDragLayer.LayoutParams params = new BaseDragLayer.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        params.ignoreInsets = true;
        int folderIndex = parent.indexOfChild(folder);
        parent.addView(this, folderIndex, params);
    }

    public void addFade(AnimatorSet animation, boolean opening) {
        animation.play(ObjectAnimator.ofFloat(this, ALPHA, opening ? DIM_ALPHA : 0f)
                .setDuration(FADE_DURATION_MS));
    }

    public static int extraSidePadding(Context context, int folderWidth, int availableWidth) {
        return Math.max(0, Math.min(Utilities.dpToPx(24, context),
                (availableWidth - folderWidth) / 2));
    }
}
