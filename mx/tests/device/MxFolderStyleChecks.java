package com.android.launcher3.mx.tests;

import com.android.launcher3.folder.ClippedFolderIconLayoutRule;
import com.android.launcher3.folder.PreviewItemDrawingParams;
import com.android.launcher3.mx.folder.MxFolderStyle;

final class MxFolderStyleChecks {
    private static final int SIZE = 100;
    private static final int INTRINSIC_ICON_SIZE = 128;

    static void run() {
        check(MxFolderStyle.fromKey("unknown") == MxFolderStyle.CLASSIC, "Default style");
        for (var style : MxFolderStyle.values()) {
            var ltr = rule(style, false);
            var rtl = rule(style, true);
            int count = style.capacity;
            check(ltr.getPreviewCapacity() == count, "Preview capacity for " + style);
            for (int i = 0; i < count; i++) {
                var preview = ltr.computePreviewItemDrawingParams(i, count, null);
                var mirrored = rtl.computePreviewItemDrawingParams(i, count, null);
                equal(SIZE, centerX(preview) + centerX(mirrored), "RTL mirror for " + style);
                equal(centerY(preview), centerY(mirrored), "RTL preserves row for " + style);
                if (style == MxFolderStyle.CLASSIC) continue;
                var opening = ltr.computeSpringAnimationItemParams(i, count + 1, 0, 4, null);
                equal(centerX(preview), centerX(opening), "Open X for " + style);
                equal(centerY(preview), centerY(opening), "Open Y for " + style);
                equal(preview.getScale(), opening.getScale(), "Open scale for " + style);
                float iconSize = preview.getScale() * INTRINSIC_ICON_SIZE;
                float dx = Math.abs(centerX(preview) - SIZE / 2f);
                float dy = Math.abs(centerY(preview) - SIZE / 2f);
                double radius = style == MxFolderStyle.CIRCLE
                        ? Math.hypot(dx + iconSize / 2, dy + iconSize / 2)
                        : Math.hypot(dx, dy) + iconSize / 2;
                // The ring fits even square icons; grids keep round icons within a round mask.
                check(radius < SIZE / 2f, "Slot extends past the round preview for " + style);
                for (int j = 0; j < i; j++) {
                    var neighbor = ltr.computePreviewItemDrawingParams(j, count, null);
                    float gap = Math.max(Math.abs(centerX(preview) - centerX(neighbor)),
                            Math.abs(centerY(preview) - centerY(neighbor)));
                    check(gap - iconSize >= SIZE * 0.005f, "Overlapping slots for " + style);
                }
            }
            var overflow = ltr.computePreviewItemDrawingParams(count, count, null);
            equal(50f, centerX(overflow), "Overflow X for " + style);
            equal(50f, centerY(overflow), "Overflow Y for " + style);
            if (style == MxFolderStyle.CIRCLE) {
                var first = ltr.computePreviewItemDrawingParams(0, 1, null);
                equal(50f, centerX(first), "Center app X");
                equal(50f, centerY(first), "Center app Y");
            }
        }
    }

    private static ClippedFolderIconLayoutRule rule(MxFolderStyle style, boolean rtl) {
        var rule = new ClippedFolderIconLayoutRule();
        rule.setStyle(style);
        rule.init(SIZE, INTRINSIC_ICON_SIZE, rtl, 4);
        return rule;
    }

    private static float centerX(PreviewItemDrawingParams params) {
        return params.getTransX() + params.getScale() * INTRINSIC_ICON_SIZE / 2;
    }

    private static float centerY(PreviewItemDrawingParams params) {
        return params.getTransY() + params.getScale() * INTRINSIC_ICON_SIZE / 2;
    }

    private static void equal(float expected, float actual, String label) {
        check(Math.abs(expected - actual) < 0.001f, label + ": " + actual);
    }

    private static void check(boolean success, String message) {
        if (!success) throw new AssertionError(message);
    }
}
