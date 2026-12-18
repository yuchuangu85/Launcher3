package com.android.launcher3.mx.tests;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;

import com.android.launcher3.CellLayout;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.PagedView;
import com.android.launcher3.mx.effects.MxPageEffect;
import com.android.launcher3.mx.effects.MxPageEffects;

import java.lang.reflect.Field;

/** Device regression runner without additional test-library dependencies. */
public class MxWorkspacePageEffectsTest extends Instrumentation {
    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            MxGridMigrationChecks.run();
            MxFolderStyleChecks.run();
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setPackage(getTargetContext().getPackageName())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            home.setComponent(home.resolveActivity(getTargetContext().getPackageManager()));
            getTargetContext().startActivity(home);
            Launcher launcher = awaitWorkspace();
            onMain(() -> assertIdentity(currentPage(launcher), "Startup without scrolling"));
            LauncherPrefs prefs = LauncherPrefs.get(launcher);
            boolean hadEffect = prefs.has(MxPageEffects.PAGE_EFFECT);
            String savedEffect = prefs.get(MxPageEffects.PAGE_EFFECT);
            try {
                for (MxPageEffect effect : MxPageEffect.values()) {
                    onMain(() -> prefs.put(MxPageEffects.PAGE_EFFECT, effect.getKey()));
                    checkEffect(launcher);
                }
            } finally {
                onMain(() -> {
                    if (hadEffect) {
                        prefs.put(MxPageEffects.PAGE_EFFECT, savedEffect);
                    } else {
                        prefs.remove(MxPageEffects.PAGE_EFFECT);
                    }
                    var workspace = launcher.getWorkspace();
                    workspace.scrollTo(workspace.getScrollX(), 0);
                    workspace.requestLayout();
                });
                waitForIdleSync();
            }
            result.putString("stream", "PASS: grid migration rules; startup and all seven effects: layout-only reset, "
                    + "uninitialized page scrolls, final layout\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", "FAIL: " + failure + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void checkEffect(Launcher launcher) throws Exception {
        onMain(() -> {
            CellLayout page = currentPage(launcher);
            // Model binding can change page geometry without changing scrollX.
            MxPageEffects.applyToPage(page, 1f, page.getWidth(), true);
            launcher.getWorkspace().requestLayout();
        });
        waitForIdleSync();
        onMain(() -> assertIdentity(currentPage(launcher), "Layout without scrolling"));
        onMain(() -> {
            var workspace = launcher.getWorkspace();
            Field scrolls = PagedView.class.getDeclaredField("mPageScrolls");
            scrolls.setAccessible(true);
            Object savedScrolls = scrolls.get(workspace);
            int savedX = workspace.getScrollX();
            try {
                scrolls.set(workspace, null);
                workspace.scrollTo(savedX + 1, 0);
                workspace.scrollTo(savedX, 0);
                assertIdentity(currentPage(launcher), "Scroll before page initialization");
            } finally {
                scrolls.set(workspace, savedScrolls);
                workspace.requestLayout();
            }
        });
        waitForIdleSync();
        onMain(() -> assertIdentity(currentPage(launcher), "Final layout"));
    }

    private Launcher awaitWorkspace() throws Exception {
        long deadline = SystemClock.uptimeMillis() + 20000;
        boolean[] ready = {false};
        Launcher[] activity = {null};
        while (SystemClock.uptimeMillis() < deadline) {
            waitForIdleSync();
            onMain(() -> {
                Launcher launcher = Launcher.ACTIVITY_TRACKER.getCreatedContext();
                activity[0] = launcher;
                ready[0] = launcher != null && !launcher.isWorkspaceLoading()
                        && launcher.getWorkspace().getChildCount() > 0
                        && currentPage(launcher).isLaidOut();
            });
            if (ready[0]) return activity[0];
            SystemClock.sleep(100);
        }
        throw new AssertionError("Workspace did not finish binding/layout");
    }

    private static CellLayout currentPage(Launcher launcher) {
        var workspace = launcher.getWorkspace();
        return (CellLayout) workspace.getChildAt(workspace.getCurrentPage());
    }

    private static void assertIdentity(View page, String stage) {
        equal(0f, page.getRotationY(), stage + " rotationY");
        equal(0f, page.getRotation(), stage + " rotation");
        equal(0f, page.getTranslationX(), stage + " translationX");
        equal(1f, page.getScaleX(), stage + " scaleX");
        equal(1f, page.getScaleY(), stage + " scaleY");
        equal(1f, page.getAlpha(), stage + " alpha");
    }

    private static void equal(float expected, float actual, String message) {
        if (!Float.isFinite(actual) || Math.abs(expected - actual) > 0.0001f) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }

    private void onMain(CheckedRunnable action) throws Exception {
        Throwable[] failure = {null};
        runOnMainSync(() -> {
            try {
                action.run();
            } catch (Throwable error) {
                failure[0] = error;
            }
        });
        if (failure[0] != null) throw new AssertionError(failure[0]);
    }

    private interface CheckedRunnable {
        void run() throws Exception;
    }
}
