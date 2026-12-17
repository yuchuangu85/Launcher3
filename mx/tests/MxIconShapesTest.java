import androidx.graphics.shapes.RoundedPolygonKt;
import androidx.graphics.shapes.SvgPathParser;
import com.android.launcher3.mx.icons.MxIconShapes;
import com.android.launcher3.shapes.IconShapeModel;
import com.android.launcher3.shapes.ShapesProvider;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Dependency-free JVM checks for the shape selector catalog and preference fallback. */
class MxIconShapesTest {
    public static void main(String[] args) {
        MxIconShapes selector = MxIconShapes.INSTANCE;
        List<IconShapeModel> options = selector.getOptions();
        IconShapeModel[] builtIns = ShapesProvider.INSTANCE.getIconShapes();
        check(options.size() == builtIns.length + 1, "Expose every built-in plus system");
        check(options.getFirst().getKey().isEmpty(), "System must be first");
        check(selector.resolve(null) == options.getFirst(), "Null falls back to system");
        check(selector.resolve("") == options.getFirst(), "Empty key selects system");
        check(selector.resolve("removed-shape") == options.getFirst(),
                "Unavailable preferences must fall back to system");

        Set<String> keys = new HashSet<>();
        for (IconShapeModel option : options) {
            check(keys.add(option.getKey()), "Shape keys must be unique");
            check(selector.resolve(option.getKey()) == option, "Each key round-trips");
            check(option.getTitleId() != 0, "Every shape has a localized label");
        }
        for (int i = 0; i < builtIns.length; i++) {
            check(options.get(i + 1) == builtIns[i], "Reuse original shape metadata and order");
            check(!builtIns[i].getPathString().isEmpty(), "Built-in shape has a preview path");
        }
        checkRoundness(selector);
        System.out.println("PASS: " + options.size() + " presets, custom roundness, and fallback");
    }

    private static void checkRoundness(MxIconShapes selector) {
        check(selector.findOverride("") == null, "System means no override");
        check(selector.roundnessForKey("arch") == null, "Arch is not a slider selection");
        for (String key : List.of("mx_roundness:", "mx_roundness:x", "mx_roundness:0",
                "mx_roundness:100", "mx_roundness:-1", "mx_roundness:9999999999")) {
            check(selector.roundnessForKey(key) == null, "Invalid roundness: " + key);
            check(selector.resolve(key) == selector.getOptions().getFirst(), "Invalid fallback");
        }
        if (!selector.getSupportsRoundness()) return;

        check(selector.keyForRoundness(-1f).equals("square"), "Left reuses the square key");
        check(selector.keyForRoundness(2f).equals("circle"), "Right reuses the circle key");
        check(selector.keyForRoundness(Float.NaN).isEmpty(), "Non-finite fallback");
        check(selector.keyForRoundness(0.503f).equals(selector.keyForRoundness(0.5f)),
                "Commit the nearest representable value");

        Set<String> paths = new HashSet<>();
        float previousFolderRadius = 0f;
        for (int percent = 0; percent <= 100; percent++) {
            float progress = percent / 100f;
            String key = selector.keyForRoundness(progress);
            check(selector.roundnessForKey(key) == progress, "Roundness must round-trip: " + key);
            IconShapeModel shape = selector.resolve(key);
            check(shape.getKey().equals(key), "Model must retain custom key: " + key);
            check(paths.add(shape.getPathString()), "Each committed value has distinct geometry");
            check(shape.getFolderRadiusRatio() > previousFolderRadius, "Folder rounding increases");
            previousFolderRadius = shape.getFolderRadiusRatio();
            if (percent > 0 && percent < 100) {
                var features = SvgPathParser.parseFeatures(shape.getPathString());
                var bounds = RoundedPolygonKt.RoundedPolygon(features, 50f, 50f)
                        .calculateBounds(new float[4], false);
                check(bounds[0] >= -0.1f && bounds[1] >= -0.1f
                                && bounds[2] <= 100.1f && bounds[3] <= 100.1f,
                        "Mask stays within the icon viewport: " + key + " " + Arrays.toString(bounds));
                check(bounds[2] - bounds[0] > 97f && bounds[3] - bounds[1] > 97f,
                        "Mask preserves icon scale: " + key);
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
