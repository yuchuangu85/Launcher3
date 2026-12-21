package com.android.launcher3.mx.tests;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.CellLayout;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.LauncherState;
import com.android.launcher3.PagedView;
import com.android.launcher3.mx.effects.MxPageEffect;
import com.android.launcher3.mx.effects.MxPageEffects;
import com.android.launcher3.mx.icons.MxIconSize;

import java.lang.reflect.Field;

/** Device regression runner without additional test-library dependencies. */
public class MxWorkspacePageEffectsTest extends Instrumentation {
    private boolean mFullscreenFolderOnly;

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        mFullscreenFolderOnly = arguments != null
                && "true".equals(arguments.getString("fullscreenFolder"));
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        try {
            if (!mFullscreenFolderOnly) {
                MxGridMigrationChecks.run();
                MxFolderStyleChecks.run();
            }
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setPackage(getTargetContext().getPackageName())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            home.setComponent(home.resolveActivity(getTargetContext().getPackageManager()));
            getTargetContext().startActivity(home);
            Launcher launcher = awaitWorkspace();
            if (mFullscreenFolderOnly) {
                MxFullscreenFolderChecks.run(this, launcher);
                result.putString("stream", "PASS: fullscreen folder 12/13 apps and popup reopen\n");
                finish(Activity.RESULT_OK, result);
                return;
            }
            onMain(() -> assertIdentity(currentPage(launcher), "Startup without scrolling"));
            onMain(() -> checkAllAppsPadding(launcher));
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
            String iconSizes = checkIconSize(launcher);
            result.putString("stream", "PASS: grid migration, workspace effects and live icon sizing: "
                    + iconSizes + "\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            result.putString("stream", "FAIL: " + failure + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private String checkIconSize(Launcher launcher) throws Exception {
        var prefs = LauncherPrefs.get(launcher);
        boolean hadSetting = prefs.has(MxIconSize.ICON_SIZE);
        int saved = prefs.get(MxIconSize.ICON_SIZE);
        try {
            int[] normal = measureIconsAt(launcher, MxIconSize.DEFAULT_PERCENT);
            int[] small = measureIconsAt(launcher, MxIconSize.MIN_PERCENT);
            if (small[0] <= 0 || small[1] <= 0 || small[0] >= normal[0] || small[1] >= normal[1]) {
                throw new AssertionError("Expected smaller workspace and drawer drawables: "
                        + normal[0] + "/" + normal[1] + " -> " + small[0] + "/" + small[1]);
            }
            int[] reset = measureIconsAt(launcher, MxIconSize.DEFAULT_PERCENT);
            equal(normal[0], reset[0], "Default workspace icon restored");
            equal(normal[1], reset[1], "Default drawer icon restored");
            return "workspace " + normal[0] + " -> " + small[0] + " px; drawer "
                    + normal[1] + " -> " + small[1] + " px";
        } finally {
            onMain(() -> {
                launcher.getStateManager().goToState(LauncherState.NORMAL, false);
                if (hadSetting) {
                    prefs.put(MxIconSize.ICON_SIZE, saved);
                } else {
                    prefs.remove(MxIconSize.ICON_SIZE);
                }
            });
        }
    }

    private int[] measureIconsAt(Launcher launcher, int percent) throws Exception {
        onMain(() -> {
            launcher.getStateManager().goToState(LauncherState.NORMAL, false);
            LauncherPrefs.get(launcher).put(MxIconSize.ICON_SIZE, percent);
        });
        awaitWorkspace();
        int[] sizes = new int[2];
        onMain(() -> {
            sizes[0] = findIconWidth(launcher.getWorkspace());
            // A default workspace may only have app icons in the dock.
            if (sizes[0] == 0) sizes[0] = findIconWidth(launcher.getHotseat());
            launcher.getStateManager().goToState(LauncherState.ALL_APPS, false);
        });
        waitForIdleSync();
        onMain(() -> sizes[1] = findIconWidth(launcher.getAppsView().getActiveRecyclerView()));
        return sizes;
    }

    private static int findIconWidth(View view) {
        if (view instanceof BubbleTextView icon && icon.getIcon() != null) {
            return icon.getIcon().getBounds().width();
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                int width = findIconWidth(group.getChildAt(i));
                if (width > 0) return width;
            }
        }
        return 0;
    }

    private static void checkAllAppsPadding(Launcher launcher) {
        var profile = launcher.getDeviceProfile();
        var idp = profile.inv;
        // Run on a device with fewer custom workspace columns than its default grid.
        if (profile.isVerticalBarLayout() || idp.numColumns >= idp.getWorkspaceColumnsForAllApps()) {
            return;
        }
        var allApps = profile.getAllAppsProfile();
        int left = allApps.getLeftRightMargin() + allApps.getPadding().left;
        int right = allApps.getLeftRightMargin() + allApps.getPadding().right;
        if (left < 0 || right < 0) {
            throw new AssertionError("All Apps extends beyond the screen: " + left + ", " + right);
        }
        android.util.Log.i("MxWorkspacePageEffectsTest",
                "All Apps padding with custom workspace columns: " + left + ", " + right);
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

    void onMain(CheckedRunnable action) throws Exception {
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

    interface CheckedRunnable {
        void run() throws Exception;
    }
}
