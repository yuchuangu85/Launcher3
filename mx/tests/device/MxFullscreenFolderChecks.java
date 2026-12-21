package com.android.launcher3.mx.tests;

import android.animation.AnimatorSet;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.view.OneShotPreDrawListener;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.CellLayout;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.LauncherSettings.Favorites;
import com.android.launcher3.R;
import com.android.launcher3.celllayout.CellLayoutLayoutParams;
import com.android.launcher3.folder.Folder;
import com.android.launcher3.folder.FolderGridOrganizer;
import com.android.launcher3.folder.FolderIcon;
import com.android.launcher3.folder.FolderPagedView;
import com.android.launcher3.folder.FolderResizeAnimation;
import com.android.launcher3.folder.PreviewItemManager;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.model.data.FolderInfo;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.mx.folder.MxFullscreenFolderBackdrop;
import com.android.launcher3.mx.folder.MxFolderOpenMode;
import com.android.launcher3.views.BaseDragLayer;

import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Run on a disposable emulator with {@code -e fullscreenFolder true}. */
final class MxFullscreenFolderChecks {
    private static final int COLUMNS = 3;
    private static final int ROWS = 4;
    private static final int CAPACITY = COLUMNS * ROWS;
    private static final int FIXTURE_ID = 0x00ffff00;
    private static final float PREVIEW_TOLERANCE_PX = 3f;
    private static final String TITLE = "Fullscreen regression";

    static void run(MxWorkspacePageEffectsTest runner, Launcher launcher) throws Exception {
        var prefs = LauncherPrefs.get(launcher);
        boolean hadMode = prefs.has(MxFolderOpenMode.PREF);
        String savedMode = prefs.get(MxFolderOpenMode.PREF);
        FolderIcon[] icon = {null};
        try {
            await(runner, () -> launcher.getAppsView().getAppsStore().getApps().length > 0,
                    "All Apps did not bind fixture source apps");
            runner.onMain(() -> {
                var workspace = launcher.getWorkspace();
                int pageIndex = workspace.getCurrentPage();
                var page = (CellLayout) workspace.getChildAt(pageIndex);
                int[] cell = new int[2];
                check(page.findCellForSpan(cell, 1, 1), "Need one vacant cell on the home page");

                var info = new FolderInfo();
                info.id = FIXTURE_ID;
                info.title = TITLE;
                info.container = Favorites.CONTAINER_DESKTOP;
                info.screenId = workspace.getScreenIdForPageIndex(pageIndex);
                info.cellX = cell[0];
                info.cellY = cell[1];
                // Skip the one-time popup footer animation, which writes an option to the DB.
                info.options = FolderInfo.FLAG_MULTI_PAGE_ANIMATION;
                for (int rank = 0; rank < CAPACITY; rank++) seedApp(launcher, info, rank);

                icon[0] = FolderIcon.inflateFolderAndIcon(R.layout.folder_icon, launcher, page,
                        info);
                check(page.addViewToCellLayout(icon[0], -1, info.getViewId(),
                        new CellLayoutLayoutParams(cell[0], cell[1], 1, 1), true),
                        "Could not attach fixture folder icon");
                prefs.put(MxFolderOpenMode.PREF, MxFolderOpenMode.FULLSCREEN.key);
            });

            Folder folder = icon[0].getFolder();
            open(runner, icon[0], "12 apps");
            runner.onMain(() -> {
                checkFullscreen(folder, 1);
                checkAnimatedClose(folder);
                seedApp(launcher, folder.getInfo(), CAPACITY);
            });

            open(runner, icon[0], "13 apps");
            FolderPagedView pager = folder.getContent();
            runner.onMain(() -> {
                checkFullscreen(folder, 2);
                int firstScroll = pager.getScrollForPage(0);
                int secondScroll = pager.getScrollForPage(1);
                check(firstScroll != secondScroll && pager.getScrollX() == firstScroll,
                        "Expected distinct laid-out pager offsets, initially on page 1");
                pager.snapToPageImmediately(1);
            });
            await(runner, () -> pager.getCurrentPage() == 1
                            && pager.getScrollX() == pager.getScrollForPage(1),
                    "Pager did not scroll to the overflow app");
            runner.onMain(() -> {
                folder.close(false);
                prefs.put(MxFolderOpenMode.PREF, MxFolderOpenMode.POPUP.key);
            });

            open(runner, icon[0], "popup reopen");
            runner.onMain(() -> {
                check(folder.findViewById(R.id.folder_name).getParent()
                                == folder.findViewById(R.id.folder_footer),
                        "Popup did not restore the title to the footer");
                int popupCapacity = FolderGridOrganizer.createFolderGridOrganizer(
                        launcher.getDeviceProfile()).getMaxItemsPerPage();
                check(folder.getContent().itemsPerPage() == popupCapacity,
                        "Popup did not restore the profile-defined page capacity");
            });
        } finally {
            runner.onMain(() -> {
                try {
                    if (icon[0] != null) {
                        Folder folder = icon[0].getFolder();
                        if (folder.isOpen()) folder.close(false);
                        if (icon[0].getParent() != null) {
                            CellLayout page = (CellLayout) icon[0].getParent().getParent();
                            page.removeView(icon[0]);
                        }
                    }
                } finally {
                    if (hadMode) {
                        prefs.put(MxFolderOpenMode.PREF, savedMode);
                    } else {
                        prefs.remove(MxFolderOpenMode.PREF);
                    }
                }
            });
        }
    }

    private static void seedApp(Launcher launcher, FolderInfo info, int rank) {
        AppInfo[] apps = launcher.getAppsView().getAppsStore().getApps();
        check(apps.length > 0, "Need a bound All Apps list to seed folder shortcuts");
        // Reuse installed app data on sparse emulator images, but give each shortcut its own ID.
        var item = apps[rank % apps.length].makeWorkspaceItem(launcher);
        item.id = FIXTURE_ID + 1 + rank;
        item.container = info.id;
        item.rank = rank;
        info.add(item);
    }

    private static void open(MxWorkspacePageEffectsTest runner, FolderIcon icon, String stage)
            throws Exception {
        await(runner, () -> icon.isLaidOut() && !icon.isLayoutRequested(),
                stage + ": fixture icon did not lay out");
        Folder folder = icon.getFolder();
        AnimatorSet[] captured = {null};
        Throwable[] captureFailure = {null};
        PreviewGeometry[] preview = {null};
        OneShotPreDrawListener[] listener = {null};
        runner.onMain(() -> {
            boolean fullscreen = MxFolderOpenMode.get(folder.getContext())
                    == MxFolderOpenMode.FULLSCREEN;
            if (fullscreen) preview[0] = capturePreview(icon);
            check(icon.performClick(), stage + ": folder icon has no click handler");
            if (fullscreen) {
                // Folder registers its own pre-draw first. Pause before any animation pulse.
                listener[0] = OneShotPreDrawListener.add(folder, () -> {
                    try {
                        captured[0] = activeAnimation(folder);
                        captured[0].pause();
                    } catch (Throwable error) {
                        captureFailure[0] = error;
                    }
                });
            }
        });
        if (preview[0] != null) {
            try {
                await(runner, () -> captured[0] != null || captureFailure[0] != null,
                        stage + ": did not capture the deferred fullscreen animation");
                runner.onMain(() -> {
                    if (captureFailure[0] != null) throw new AssertionError(captureFailure[0]);
                    checkAnimatedOpen(folder, captured[0], preview[0], stage);
                });
            } finally {
                runner.onMain(() -> listener[0].removeListener());
            }
        }
        await(runner, () -> folder.isOpen() && folder.isDropEnabled()
                        && folder.getContent().isLaidOut() && !folder.getContent().isLayoutRequested(),
                stage + ": folder did not finish opening and laying out");
    }

    private static AnimatorSet activeAnimation(Folder folder) throws ReflectiveOperationException {
        AnimatorSet animation = currentAnimation(folder);
        check(animation != null && animation.isStarted(), "Expected an active fullscreen transition");
        return animation;
    }

    private static AnimatorSet currentAnimation(Folder folder) throws ReflectiveOperationException {
        Field currentAnimator = Folder.class.getDeclaredField("mCurrentAnimator");
        currentAnimator.setAccessible(true);
        return (AnimatorSet) currentAnimator.get(folder);
    }

    private static void checkAnimatedOpen(Folder folder, AnimatorSet animation,
            PreviewGeometry preview, String stage) throws ReflectiveOperationException {
        BubbleTextView[] icons = currentIcons(folder);
        View title = folder.findViewById(R.id.folder_name);
        View footer = folder.findViewById(R.id.folder_footer);
        try {
            animation.setCurrentPlayTime(0);
            checkSettled(folder, stage + " open start: Folder");
            check(title.getAlpha() == 0f && footer.getAlpha() == 0f,
                    stage + ": title and footer must start faded without fading Folder");
            int matched = 0;
            Rect bounds = new Rect();
            for (BubbleTextView icon : icons) {
                PreviewSlot slot = preview.slots().get(icon.getTag());
                float expectedX = slot == null ? preview.centerX() : slot.x();
                float expectedY = slot == null ? preview.centerY() : slot.y();
                if (slot != null) matched++;
                icon.getIconBounds(bounds);
                float[] center = {bounds.exactCenterX(), bounds.exactCenterY()};
                float scale = preview.dragLayer().getDescendantCoordRelativeToSelf(icon, center);
                check(Math.hypot(center[0] - expectedX, center[1] - expectedY)
                                <= PREVIEW_TOLERANCE_PX,
                        stage + ": wrong preview origin for " + icon.getTag() + ", expected ("
                                + expectedX + ", " + expectedY + "), got ("
                                + center[0] + ", " + center[1] + ")");
                check(icon.getScaleX() > 0f && icon.getScaleX() <= 1f
                                && icon.getScaleX() == icon.getScaleY(),
                        stage + ": icon must start at a uniform preview scale");
                check(icon.getAlpha() == (slot == null ? 0f : 1f),
                        stage + ": only preview-slot icons should be visible at the start");
                if (slot != null) {
                    float expectedSize = Math.max(bounds.width() * 0.1f,
                            Math.min(bounds.width(), slot.size()));
                    check(Math.abs(bounds.width() * scale - expectedSize) <= PREVIEW_TOLERANCE_PX,
                            stage + ": icon did not start at its preview size: " + icon.getTag());
                } else {
                    check(icon.getScaleX() < 1f, stage + ": non-preview icon must start shrunk");
                }
            }
            check(matched >= 2 && matched < icons.length,
                    stage + ": expected both preview-slot and panel-center starts");
            checkMotionAtMidpoint(folder, animation, icons, stage + " open");
        } finally {
            animation.end();
        }
        checkSettled(folder, stage + " open end: Folder");
        for (BubbleTextView icon : icons) checkSettled(icon, stage + " open end: icon");
        check(title.getAlpha() == 1f && footer.getAlpha() == 1f,
                stage + ": title and footer must be restored after opening");
        checkNoAnimator(folder);
    }

    private static void checkAnimatedClose(Folder folder) throws ReflectiveOperationException {
        BubbleTextView[] icons = currentIcons(folder);
        ViewGroup dragLayer = (ViewGroup) folder.getParent();
        View backdrop = dragLayer.getChildAt(dragLayer.indexOfChild(folder) - 1);
        check(backdrop instanceof MxFullscreenFolderBackdrop, "Expected fullscreen backdrop");
        folder.close(true);
        AnimatorSet animation = activeAnimation(folder);
        try {
            animation.setCurrentPlayTime(0);
            checkSettled(folder, "Close start: Folder");
            for (BubbleTextView icon : icons) checkSettled(icon, "Close start: icon");
            checkMotionAtMidpoint(folder, animation, icons, "Close");
        } finally {
            animation.end();
        }
        check(!folder.isOpen() && folder.getParent() == null && backdrop.getParent() == null,
                "Animated close must detach Folder and its backdrop");
        checkSettled(folder, "Close end: Folder");
        for (BubbleTextView icon : icons) checkSettled(icon, "Close end: icon");
        check(folder.findViewById(R.id.folder_name).getAlpha() == 1f
                        && folder.findViewById(R.id.folder_footer).getAlpha() == 1f,
                "Close must restore the title and footer alpha");
        checkNoAnimator(folder);
    }

    private static void checkMotionAtMidpoint(Folder folder, AnimatorSet animation,
            BubbleTextView[] icons, String stage) {
        animation.setCurrentPlayTime(animation.getTotalDuration() / 2);
        checkSettled(folder, stage + " midpoint: Folder");
        BubbleTextView firstMoving = null;
        boolean distinct = false;
        for (BubbleTextView icon : icons) {
            if (icon.getScaleX() > 0f && icon.getScaleX() < 1f
                    && Math.hypot(icon.getTranslationX(), icon.getTranslationY()) > 1f) {
                if (firstMoving == null) {
                    firstMoving = icon;
                } else if (Math.hypot(icon.getTranslationX() - firstMoving.getTranslationX(),
                        icon.getTranslationY() - firstMoving.getTranslationY()) > 1f) {
                    distinct = true;
                }
            }
        }
        check(distinct, stage + ": expected different transforms on at least two real grid icons");
    }

    private static BubbleTextView[] currentIcons(Folder folder) {
        var container = folder.getContent().getCurrentCellLayout().getShortcutsAndWidgets();
        BubbleTextView[] icons = new BubbleTextView[container.getChildCount()];
        for (int i = 0; i < icons.length; i++) {
            icons[i] = (BubbleTextView) container.getChildAt(i);
        }
        return icons;
    }

    private static void checkSettled(View view, String stage) {
        check(view.getTranslationX() == 0f && view.getTranslationY() == 0f
                        && view.getScaleX() == 1f && view.getScaleY() == 1f && view.getAlpha() == 1f,
                stage + ": expected identity translation, scale and alpha");
    }

    private static void checkNoAnimator(Folder folder) throws ReflectiveOperationException {
        check(currentAnimation(folder) == null, "Finished fullscreen transition retained its animator");
    }

    private static PreviewGeometry capturePreview(FolderIcon icon)
            throws ReflectiveOperationException {
        BaseDragLayer<?> dragLayer = Launcher.getLauncher(icon.getContext()).getDragLayer();
        Rect bounds = new Rect();
        icon.getPreviewBounds(bounds);
        float[] center = {bounds.exactCenterX(), bounds.exactCenterY()};
        float scale = dragLayer.getDescendantCoordRelativeToSelf(icon, center);
        var capture = PreviewItemManager.class.getDeclaredMethod("captureResizeItems");
        capture.setAccessible(true);
        Map<ItemInfo, PreviewSlot> slots = new IdentityHashMap<>();
        for (Object item : (List<?>) capture.invoke(icon.getPreviewItemManager())) {
            var slot = (FolderResizeAnimation.PreviewItem) item;
            float half = slot.getSize() / 2f;
            float[] point = {slot.getLeft() + half, slot.getTop() + half};
            dragLayer.getDescendantCoordRelativeToSelf(icon, point);
            slots.put(slot.getItem(), new PreviewSlot(point[0], point[1], slot.getSize() * scale));
        }
        return new PreviewGeometry(dragLayer, center[0], center[1], slots);
    }

    private record PreviewGeometry(BaseDragLayer<?> dragLayer, float centerX, float centerY,
            Map<ItemInfo, PreviewSlot> slots) { }

    private record PreviewSlot(float x, float y, float size) { }

    private static void await(MxWorkspacePageEffectsTest runner, BooleanSupplier condition,
            String failure) throws Exception {
        long deadline = SystemClock.uptimeMillis() + 5_000;
        boolean[] ready = {false};
        while (SystemClock.uptimeMillis() < deadline) {
            runner.waitForIdleSync();
            runner.onMain(() -> ready[0] = condition.getAsBoolean());
            if (ready[0]) return;
            SystemClock.sleep(50);
        }
        throw new AssertionError(failure);
    }

    private static void checkFullscreen(Folder folder, int pages) {
        String stage = pages == 1 ? "12 apps" : "13 apps";
        FolderPagedView pager = folder.getContent();
        check(pager.itemsPerPage() == CAPACITY, stage + ": expected 12 items per page");
        check(pager.getPageCount() == pages, stage + ": expected " + pages + " pager page(s), got "
                + pager.getPageCount());
        check(pager.getCurrentPage() == 0, stage + ": folder did not start on the first page");
        for (int index = 0; index < pages; index++) {
            CellLayout page = pager.getPageAt(index);
            check(page.getCountX() == COLUMNS && page.getCountY() == ROWS,
                    stage + ": expected a 3x4 grid on page " + index);
            int count = index == 0 ? CAPACITY : 1;
            check(page.getShortcutsAndWidgets().getChildCount() == count,
                    stage + ": expected " + count + " apps on page " + index);
            for (int cell = 0; cell < count; cell++) {
                View child = page.getChildAt(cell % COLUMNS, cell / COLUMNS);
                int rank = index * CAPACITY + cell;
                check(child instanceof BubbleTextView
                                && child.getTag() == folder.getInfo().getContents().get(rank),
                        stage + ": expected seeded app at rank " + rank);
            }
        }

        TextView title = folder.findViewById(R.id.folder_name);
        Rect titleBounds = new Rect();
        Rect gridBounds = new Rect();
        check(title != null && TITLE.contentEquals(title.getText()) && title.isShown()
                        && title.getGlobalVisibleRect(titleBounds)
                        && pager.getGlobalVisibleRect(gridBounds)
                        && titleBounds.bottom <= gridBounds.top,
                stage + ": title must be visible above the grid");

        View indicator = folder.findViewById(R.id.folder_page_indicator);
        check(indicator != null && indicator == pager.getPageIndicator(),
                stage + ": missing the real folder pager indicator");
        if (pages == 1) {
            check(indicator.getVisibility() != View.VISIBLE && !indicator.isShown(),
                    stage + ": single page must hide the pager indicator");
        } else {
            check(indicator.isShown() && indicator.getGlobalVisibleRect(new Rect()),
                    stage + ": overflow must show the pager indicator");
        }
    }

    private static void check(boolean success, String message) {
        if (!success) throw new AssertionError(message);
    }
}
