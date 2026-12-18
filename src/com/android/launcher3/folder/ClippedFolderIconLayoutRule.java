package com.android.launcher3.folder;

import com.android.launcher3.Flags;
import com.android.launcher3.mx.folder.MxFolderStyle;
import com.android.launcher3.mx.folder.MxLargeFolderLayout;

public class ClippedFolderIconLayoutRule {

    public static final int MAX_NUM_ITEMS_IN_PREVIEW = 4;
    private static final int MIN_NUM_ITEMS_IN_PREVIEW = 2;

    public static final float MIN_SCALE = 0.44f;
    public static final float MAX_SCALE = 0.51f;

    private static final float MAX_RADIUS_DILATION = 0.25f;
    // The max amount of overlap the preview items can go outside of the background bounds.
    public static final float ICON_OVERLAP_FACTOR = 1 + (MAX_RADIUS_DILATION / 2f);
    private static final float ITEM_RADIUS_SCALE_FACTOR = 1.15f;
    private static final float ITEM_RADIUS_SCALE_FACTOR_SHAPES = 1.2f;

    public static final int EXIT_INDEX = -2;
    public static final int ENTER_INDEX = -3;

    private float[] mTmpPoint = new float[2];

    private float mAvailableSpace;
    private float mRadius;
    private float mIconSize;
    private boolean mIsRtl;
    private float mBaselineIconScale;
    private int mNumFolderColumns;
    private MxFolderStyle mStyle = MxFolderStyle.CLASSIC;
    // MX: non-null while the folder is a large folder; it then owns the whole preview layout.
    private MxLargeFolderLayout mMxLarge;

    public void setMxLargeLayout(MxLargeFolderLayout layout) {
        mMxLarge = layout;
    }

    public MxLargeFolderLayout getMxLargeLayout() {
        return mMxLarge;
    }

    public void setStyle(MxFolderStyle style) {
        mStyle = style;
    }

    public MxFolderStyle getStyle() {
        return mStyle;
    }

    public int getPreviewCapacity() {
        if (mMxLarge != null) return mMxLarge.getCapacity();
        return mStyle.capacity;
    }

    /**
     * initialize the layout rule
     */
    public void init(int availableSpace, float intrinsicIconSize, boolean rtl,
            int numFolderColumns) {
        mAvailableSpace = availableSpace;
        mRadius = (
                Flags.enableLauncherIconShapes()
                        ? ITEM_RADIUS_SCALE_FACTOR_SHAPES
                        : ITEM_RADIUS_SCALE_FACTOR) * availableSpace / 2f;
        mIconSize = intrinsicIconSize;
        mIsRtl = rtl;
        mBaselineIconScale = availableSpace / intrinsicIconSize;
        mNumFolderColumns = numFolderColumns;
    }

    /**
     * Computes positions for icons in Preview.
     *
     * @param index       index of icon in folder
     * @param curNumItems current number of preview items
     * @param params      params to update for icon
     */
    public PreviewItemDrawingParams computePreviewItemDrawingParams(int index, int curNumItems,
            PreviewItemDrawingParams params) {
        if (mMxLarge != null) {
            if (params == null) params = new PreviewItemDrawingParams(0, 0, 0);
            mMxLarge.place(index, curNumItems, mIconSize, mIsRtl, params);
            return params;
        }
        float totalScale = scaleForItem(curNumItems, 0);
        float transX;
        float transY;

        if (mStyle != MxFolderStyle.CLASSIC) {
            getCustomPosition(index, totalScale, mTmpPoint);
        } else if (index == EXIT_INDEX) {
            // 0 1 * <-- Exit position (row 0, col 2)
            // 2 3
            getGridPosition(0, 2, mTmpPoint);
        } else if (index == ENTER_INDEX) {
            // 0 1
            // 2 3 * <-- Enter position (row 1, col 2)
            getGridPosition(1, 2, mTmpPoint);
        } else if (index >= MAX_NUM_ITEMS_IN_PREVIEW) {
            // Items beyond those displayed in the preview are animated to the center
            mTmpPoint[0] = mTmpPoint[1] = mAvailableSpace / 2 - (mIconSize * totalScale) / 2;
        } else {
            getPosition(index, curNumItems, mTmpPoint);
        }

        transX = mTmpPoint[0];
        transY = mTmpPoint[1];

        if (params == null) {
            params = new PreviewItemDrawingParams(transX, transY, totalScale);
        } else {
            params.update(transX, transY, totalScale);
        }
        return params;
    }

    /**
     * Computes positions for icons in folder as part of spring animation. Here both preview icons
     * and the rest of the content icons are animated along the same grid.
     *
     * @param index          index of icon in folder
     * @param numItemsInPage current number of items in page
     * @param params         params to update for icon
     */
    public PreviewItemDrawingParams computeSpringAnimationItemParams(int index, int numItemsInPage,
            int page, int numFolderColumns, PreviewItemDrawingParams params) {
        if (mMxLarge != null) {
            if (params == null) params = new PreviewItemDrawingParams(0, 0, 0);
            mMxLarge.place(index, numItemsInPage, mIconSize, mIsRtl, params);
            return params;
        }
        float totalScale = scaleForItem(numItemsInPage, page);
        float transX;
        float transY;

        if (mStyle != MxFolderStyle.CLASSIC) {
            if (index < getPreviewCapacity()) {
                getCustomPosition(index, totalScale, mTmpPoint);
            } else {
                // Hidden icons begin on the same row/column axes as the expanded folder.
                int columns = Math.max(1, numFolderColumns);
                float step = mAvailableSpace / columns;
                float x = (index % columns + 0.5f) * step;
                mTmpPoint[0] = (mIsRtl ? mAvailableSpace - x : x) - mIconSize * totalScale / 2;
                mTmpPoint[1] = (index / columns + 0.5f) * step
                        - mIconSize * totalScale / 2;
            }
        } else if (numItemsInPage <= MAX_NUM_ITEMS_IN_PREVIEW && page == 0) {
            getPosition(index, numItemsInPage, mTmpPoint);
        } else {
            getGridPosition(index / numFolderColumns, index % numFolderColumns, mTmpPoint);
        }

        transX = mTmpPoint[0];
        transY = mTmpPoint[1];

        if (params == null) {
            params = new PreviewItemDrawingParams(transX, transY, totalScale);
        } else {
            params.update(transX, transY, totalScale);
        }
        return params;
    }

    private void getCustomPosition(int index, float scale, float[] result) {
        float x = 0.5f;
        float y = 0.5f;
        if (index == EXIT_INDEX || index == ENTER_INDEX) {
            x = 1.12f;
            y = index == EXIT_INDEX ? 0.28f : 0.72f;
        } else if (index >= 0 && index < getPreviewCapacity()) {
            if (mStyle == MxFolderStyle.CIRCLE) {
                if (index > 0) {
                    double angle = (index - 1) * Math.PI / 3 - Math.PI / 2;
                    x += 0.31f * (float) Math.cos(angle);
                    y += 0.31f * (float) Math.sin(angle);
                }
            } else {
                int columns = mStyle == MxFolderStyle.GRID_2X2 ? 2 : 3;
                float step = columns == 2 ? 0.40f : 0.26f;
                float first = 0.5f - (columns - 1) * step / 2;
                x = first + index % columns * step;
                y = first + index / columns * step;
            }
        }
        float halfIcon = mIconSize * scale / 2;
        result[0] = (mIsRtl ? 1 - x : x) * mAvailableSpace - halfIcon;
        result[1] = y * mAvailableSpace - halfIcon;
    }

    /**
     * Builds a grid based on the positioning of the items when there are
     * {@link #MAX_NUM_ITEMS_IN_PREVIEW} in the preview.
     *
     * Positions in the grid: 0 1  // 0 is row 0, col 1
     * 2 3  // 3 is row 1, col 1`
     */
    private void getGridPosition(int row, int col, float[] result) {
        // We use position 0 and 3 to calculate the x and y distances between items.
        getPosition(0, 4, result);
        float left = result[0];
        float top = result[1];

        getPosition(3, 4, result);
        float dx = result[0] - left;
        float dy = result[1] - top;

        result[0] = left + (col * dx);
        result[1] = top + (row * dy);
    }

    private void getPosition(int index, int curNumItems, float[] result) {
        // The case of two items is homomorphic to the case of one.
        curNumItems = Math.max(curNumItems, 2);

        // We model the preview as a circle of items starting in the appropriate piece of the
        // upper left quadrant (to achieve horizontal and vertical symmetry).
        double theta0 = mIsRtl ? 0 : Math.PI;

        // In RTL we go counterclockwise
        int direction = mIsRtl ? 1 : -1;

        double thetaShift = 0;
        if (curNumItems == 3) {
            thetaShift = Math.PI / 2;
        } else if (curNumItems == 4) {
            thetaShift = Math.PI / 4;
        }
        theta0 += direction * thetaShift;

        // We want the items to appear in reading order. For the case of 1, 2 and 3 items, this
        // is natural for the circular model. With 4 items, however, we need to swap the 3rd and
        // 4th indices to achieve reading order.
        if (curNumItems == 4 && index == 3) {
            index = 2;
        } else if (curNumItems == 4 && index == 2) {
            index = 3;
        }

        float radius = getRadius(curNumItems);
        double theta = theta0 + index * (2 * Math.PI / curNumItems) * direction;
        float halfIconSize = (mIconSize * scaleForItem(curNumItems, 0)) / 2;

        // Map the location along the circle, and offset the coordinates to represent the center
        // of the icon, and to be based from the top / left of the preview area. The y component
        // is inverted to match the coordinate system.
        result[0] = mAvailableSpace / 2 + (float) (radius * Math.cos(theta) / 2) - halfIconSize;
        result[1] = mAvailableSpace / 2 + (float) (-radius * Math.sin(theta) / 2) - halfIconSize;
    }

    private float getRadius(int numItems) {
        float radiusDilation = Flags.enableLauncherIconShapes() ? radiusDilationForItems(numItems)
                : MAX_RADIUS_DILATION;
        if (Flags.enableLauncherIconShapes()) {
            // Just give custom radius weights for each # of icons.
            return mRadius * (1 + radiusDilation);
        } else {
            // Increase radius from 0 up to MAX_RADIUS_DILATION as the number of items increases.
            return mRadius * (1 + radiusDilation * (numItems - MIN_NUM_ITEMS_IN_PREVIEW)
                    / (MAX_NUM_ITEMS_IN_PREVIEW - MIN_NUM_ITEMS_IN_PREVIEW));
        }
    }

    /**
     * Calculate Scale for Preview Icons based on current page and number of items in page.
     * @param numItems number of items in page
     * @param page current page of Folder
     * @return scale for icons in Folder
     */
    public float scaleForItem(int numItems, int page) {
        if (mMxLarge != null) return mMxLarge.itemScale(mIconSize);
        switch (mStyle) {
            case GRID_2X2: return 0.38f * mBaselineIconScale;
            case GRID_3X3: return 0.24f * mBaselineIconScale;
            case CIRCLE: return 0.26f * mBaselineIconScale;
            default: break;
        }
        float scale;
        if (page > 0) {
            scale = MIN_SCALE;
        } else if (numItems <= 3) {
            scale = MAX_SCALE;
        } else {
            scale = MIN_SCALE;
        }
        return scale * mBaselineIconScale;
    }

    private float radiusDilationForItems(int numItems) {
        if (numItems == 3) {
            return 0.15f;
        } else if (numItems == MAX_NUM_ITEMS_IN_PREVIEW) {
            return 0.12f;
        } else {
            return 0;
        }
    }

    public float getIconSize() {
        return mIconSize;
    }
}
