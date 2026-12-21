package com.android.launcher3.mx.folder;

import android.content.Context;
import android.graphics.Point;
import android.graphics.Rect;

import com.android.launcher3.Utilities;

/** Screen-space sizing for the fixed fullscreen grid; the pager still owns item placement. */
public final class MxFullscreenFolderLayout {
    public static final int COLUMNS = 3;
    public static final int ROWS = 4;

    public final Rect area;
    public final int titleHeight;
    public final int indicatorHeight;
    public final int cellWidth;
    public final int cellHeight;

    public MxFullscreenFolderLayout(Context context, Rect area, Point spacing) {
        this.area = new Rect(area);
        titleHeight = Math.min(Utilities.dpToPx(64, context), Math.max(1, area.height() / 5));
        indicatorHeight = Math.min(Utilities.dpToPx(44, context), Math.max(1, area.height() / 7));
        int gridWidth = Math.min(area.width(), Utilities.dpToPx(432, context));
        int gridHeight = Math.min(area.height() - titleHeight - indicatorHeight,
                Utilities.dpToPx(416, context));
        cellWidth = Math.max(1, (gridWidth - (COLUMNS - 1) * spacing.x) / COLUMNS);
        cellHeight = Math.max(1, (gridHeight - (ROWS - 1) * spacing.y) / ROWS);
    }
}
