package com.android.launcher3.mx.folder;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Picture;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.FloatProperty;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewRootImpl;
import android.view.WindowManager;

import com.android.internal.graphics.drawable.BackgroundBlurDrawable;
import com.android.launcher3.AbstractFloatingView;
import com.android.launcher3.dragndrop.DragView;
import com.android.launcher3.views.BaseDragLayer;

import java.util.ArrayList;
import java.util.function.Consumer;

/** Visual-only, full DragLayer backdrop drawn immediately below the open folder. */
public final class MxFullscreenFolderBackdrop extends View {
    private static final String TAG = "MxFullscreenFolder";
    private static final int FADE_DURATION_MS = 200;
    private static final int SCRIM_ALPHA = 0x99;
    private static final float BLUR_RADIUS_DP = 32f;
    private static final float RECORDING_SCALE = 0.5f;

    private static final FloatProperty<MxFullscreenFolderBackdrop> REVEAL =
            new FloatProperty<>("backdropReveal") {
                @Override
                public Float get(MxFullscreenFolderBackdrop view) {
                    return view.mReveal;
                }

                @Override
                public void setValue(MxFullscreenFolderBackdrop view, float value) {
                    view.setReveal(value);
                }
            };

    private final Paint mErasePaint = new Paint();
    private final Paint mFadePaint = new Paint();
    private final Consumer<Boolean> mBlurStateListener = this::onCrossWindowBlurChanged;

    private RenderNode mSnapshot;
    private int mSnapshotWidth;
    private int mSnapshotHeight;
    private float mReveal;

    private WindowManager mWindowManager;
    private Drawable mWallpaperBlur;
    private boolean mWallpaperBlurUnavailable;
    private boolean mCrossWindowBlurEnabled;

    public MxFullscreenFolderBackdrop(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setFocusable(false);
        setClickable(false);
        setLongClickable(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            mErasePaint.setBlendMode(BlendMode.DST_OUT);
            mFadePaint.setBlendMode(BlendMode.PLUS);
        }
    }

    public void attach(BaseDragLayer<?> parent, View folder) {
        if (getParent() == parent) {
            return;
        }
        detach();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && parent.isHardwareAccelerated()
                && parent.getWidth() > 0 && parent.getHeight() > 0) {
            capture(parent, folder);
        }

        BaseDragLayer.LayoutParams params = new BaseDragLayer.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        params.ignoreInsets = true;
        parent.addView(this, parent.indexOfChild(folder), params);
    }

    public void addFade(AnimatorSet animation, boolean opening) {
        animation.play(ObjectAnimator.ofFloat(this, REVEAL, opening ? 1f : 0f)
                .setDuration(FADE_DURATION_MS));
    }

    public void detach() {
        if (getParent() instanceof ViewGroup parent) {
            parent.removeView(this);
        }
        release();
        mReveal = 0f;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && mSnapshot != null) {
            mWindowManager = getContext().getSystemService(WindowManager.class);
            if (mWindowManager != null) {
                mWindowManager.addCrossWindowBlurEnabledListener(
                        getContext().getMainExecutor(), mBlurStateListener);
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        release();
        super.onDetachedFromWindow();
    }

    private void release() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && mWindowManager != null) {
            mWindowManager.removeCrossWindowBlurEnabledListener(mBlurStateListener);
            mWindowManager = null;
        }
        mCrossWindowBlurEnabled = false;
        mWallpaperBlurUnavailable = false;
        if (mWallpaperBlur != null) {
            mWallpaperBlur.setVisible(false, false);
            mWallpaperBlur = null;
        }
        if (mSnapshot != null) {
            mSnapshot.discardDisplayList();
            mSnapshot = null;
        }
    }

    private void setReveal(float reveal) {
        mReveal = Math.max(0f, Math.min(1f, reveal));
        updateWallpaperBlur();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateWallpaperBlur();
    }

    private void onCrossWindowBlurChanged(boolean enabled) {
        if (mWindowManager == null) {
            return;
        }
        mCrossWindowBlurEnabled = enabled;
        updateWallpaperBlur();
        invalidate();
    }

    private void updateWallpaperBlur() {
        boolean visible = mCrossWindowBlurEnabled && mReveal > 0f && hasSnapshotForCurrentSize();
        if (visible && !mWallpaperBlurUnavailable && mWallpaperBlur == null) {
            mWallpaperBlur = createWallpaperBlur();
            mWallpaperBlurUnavailable = mWallpaperBlur == null;
        }
        if (mWallpaperBlur != null) {
            mWallpaperBlur.setVisible(visible, false);
            mWallpaperBlur.setAlpha(Math.round(255 * mReveal));
        }
    }

    private boolean hasSnapshotForCurrentSize() {
        return mSnapshot != null && mSnapshot.hasDisplayList()
                && getWidth() == mSnapshotWidth && getHeight() == mSnapshotHeight;
    }

    private Drawable createWallpaperBlur() {
        // Optional regional compositor blur, as used by MX glass. The SDK stubs do not
        // guarantee that a standalone APK can call either hidden method on the device.
        Drawable region = null;
        try {
            ViewRootImpl root = getViewRootImpl();
            BackgroundBlurDrawable blur = root == null ? null : root.createBackgroundBlurDrawable();
            if (blur != null) {
                region = blur;
                blur.setBlurRadius(Math.min(100, Math.round(blurRadiusPx())));
                blur.setBounds(0, 0, mSnapshotWidth, mSnapshotHeight);
            }
            return blur;
        } catch (RuntimeException | LinkageError e) {
            if (region != null) {
                region.setVisible(false, false);
            }
            Log.d(TAG, "Wallpaper blur is not available", e);
            return null;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int alpha = Math.round(255 * mReveal);
        if (alpha == 0) {
            return;
        }
        int width = getWidth();
        int height = getHeight();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !canvas.isHardwareAccelerated()
                || !hasSnapshotForCurrentSize()) {
            canvas.drawColor(Color.argb(Math.round(SCRIM_ALPHA * mReveal), 0, 0, 0));
            return;
        }

        // Remove the sharp workspace, revealing the live wallpaper through transparent pixels.
        // During a fade, add the premultiplied blurred frame to the remaining sharp frame.
        // The temporary layer also isolates BackgroundBlurDrawable's own SRC clear.
        mErasePaint.setAlpha(alpha);
        canvas.drawRect(0, 0, width, height, mErasePaint);
        int save = canvas.getSaveCount();
        if (alpha < 255) {
            mFadePaint.setAlpha(alpha);
            canvas.saveLayer(0, 0, width, height, mFadePaint);
        }
        if (mWallpaperBlur != null && mWallpaperBlur.isVisible()) {
            mWallpaperBlur.draw(canvas);
        }
        int scaleSave = canvas.save();
        canvas.scale((float) width / mSnapshot.getWidth(),
                (float) height / mSnapshot.getHeight());
        canvas.drawRenderNode(mSnapshot);
        canvas.restoreToCount(scaleSave);
        canvas.drawColor(Color.argb(SCRIM_ALPHA, 0, 0, 0));
        canvas.restoreToCount(save);
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.S)
    private void capture(BaseDragLayer<?> parent, View folder) {
        ArrayList<View> excluded = new ArrayList<>();
        ArrayList<View> hardwareLayers = new ArrayList<>();
        RenderNode node = new RenderNode("MxFullscreenFolderBackdrop");
        try {
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child == folder || child instanceof AbstractFloatingView
                        || child instanceof DragView
                        || child instanceof MxFullscreenFolderBackdrop) {
                    // A legacy animation can still draw a hidden child; skip the snapshot.
                    if (child.getAnimation() != null) {
                        return;
                    }
                    if (child.getVisibility() == VISIBLE) {
                        excluded.add(child);
                        child.setTransitionVisibility(INVISIBLE);
                    }
                } else {
                    removeHardwareLayersForRecording(child, hardwareLayers);
                }
            }

            // Like Quickstep's SnapshotRenderer, flatten into a Picture first. A direct
            // RecordingCanvas draw can retain live child RenderNodes instead of freezing Home.
            // In particular, keep the live DragView outside the snapshot and above the folder.
            int width = parent.getWidth();
            int height = parent.getHeight();
            Picture picture = new Picture();
            Canvas pictureCanvas = picture.beginRecording(width, height);
            try {
                parent.draw(pictureCanvas);
            } finally {
                picture.endRecording();
            }

            int recordingWidth = Math.max(1, Math.round(width * RECORDING_SCALE));
            int recordingHeight = Math.max(1, Math.round(height * RECORDING_SCALE));
            node.setPosition(0, 0, recordingWidth, recordingHeight);
            Canvas recording = node.beginRecording();
            try {
                recording.scale((float) recordingWidth / width, (float) recordingHeight / height);
                picture.draw(recording);
            } finally {
                node.endRecording();
            }
            float radius = blurRadiusPx() * RECORDING_SCALE;
            node.setRenderEffect(
                    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
            mSnapshotWidth = width;
            mSnapshotHeight = height;
            mSnapshot = node;
        } catch (RuntimeException | LinkageError e) {
            node.discardDisplayList();
            Log.w(TAG, "Could not capture Home; using scrim only", e);
        } finally {
            for (View view : hardwareLayers) {
                view.setLayerType(LAYER_TYPE_HARDWARE, null);
            }
            for (View view : excluded) {
                view.setTransitionVisibility(VISIBLE);
            }
        }
    }

    private static void removeHardwareLayersForRecording(
            View view, ArrayList<View> hardwareLayers) {
        if (view.getLayerType() == LAYER_TYPE_HARDWARE) {
            hardwareLayers.add(view);
            view.setLayerType(LAYER_TYPE_NONE, null);
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                removeHardwareLayersForRecording(group.getChildAt(i), hardwareLayers);
            }
        }
    }

    private float blurRadiusPx() {
        return BLUR_RADIUS_DP * getResources().getDisplayMetrics().density;
    }
}
