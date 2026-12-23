import com.android.launcher3.mx.effects.MxFireworkMath;
import com.android.launcher3.mx.effects.MxRemovalAction;
import com.android.launcher3.mx.effects.MxRemovalEffect;
import java.util.HashSet;
import java.util.Set;

/** Dependency-free JVM checks for icon removal effects, defaults, and firework launch math. */
class MxRemovalEffectsTest {
    public static void main(String[] args) {
        checkCatalog();
        checkFireworkLaunchPlans();
        checkFireworkCurves();
        checkFireworkColorEnhancement();
        System.out.println("PASS: 6 removal effects, defaults, firework trajectories, and color lift");
    }

    private static void checkCatalog() {
        MxRemovalEffect[] all = MxRemovalEffect.values();
        check(all.length == 6, "Expected 6 removal effect options");
        Set<String> keys = new HashSet<>();
        for (MxRemovalEffect effect : all) {
            check(keys.add(effect.getKey()), "Effect keys must be unique: " + effect.getKey());
            check(effect.getLabel() != 0, "Label resource must exist: " + effect);
            check(effect.getDescription() != 0, "Description resource must exist: " + effect);
            check(MxRemovalEffect.fromKey(effect.getKey(), MxRemovalEffect.NONE) == effect,
                    "Effect key must round-trip: " + effect.getKey());
        }
        check(MxRemovalEffect.fromKey(null, MxRemovalEffect.DISSOLVE) == MxRemovalEffect.DISSOLVE,
                "Null key must return fallback");
        check(MxRemovalEffect.fromKey("unknown", MxRemovalEffect.FIREWORK)
                == MxRemovalEffect.FIREWORK, "Unknown key must return fallback");
        check(MxRemovalAction.DELETE.getDefaultEffect() == MxRemovalEffect.DISSOLVE,
                "Delete default preserves existing dissolve effect");
        check(MxRemovalAction.UNINSTALL.getDefaultEffect() == MxRemovalEffect.FIREWORK,
                "Uninstall default uses firework launch effect");
    }

    private static void checkFireworkLaunchPlans() {
        MxFireworkMath math = MxFireworkMath.INSTANCE;
        // Phone portrait: bottom-hotseat icon shoots high into the upper sky.
        var bottom = math.planLaunch(540f, 2100f, 168f, 1080f, 2400f, 3f, 0.3f, false);
        checkFinitePlan(bottom);
        check(bottom.getStartX() == 540f && bottom.getStartY() == 2100f,
                "Normal icon must launch from its original position");
        check(bottom.getApexY() < bottom.getStartY() - 800f,
                "Hotseat icon must shoot well into upper sky");
        check(bottom.getApexX() > 0f && bottom.getApexX() < 1080f,
                "Apex X must remain inside viewport");

        // Top-row icon still climbs visibly upward without escaping above top edge.
        var topRow = math.planLaunch(120f, 320f, 168f, 1080f, 2400f, 3f, -0.8f, false);
        checkFinitePlan(topRow);
        check(topRow.getApexY() < topRow.getStartY(), "Top-row icon must still launch upward");
        check(topRow.getApexY() > 0f, "Top-row apex must remain on screen");
        check(topRow.getApexX() >= topRow.getBurstRadius() * 0.8f,
                "Left-edge icon curves gently inward so burst is not clipped");

        // Fallback from top drop target launches from lower-center so it has vertical runway.
        var topFallback = math.planLaunch(540f, 140f, 60f, 1080f, 2400f, 3f, 0f, true);
        checkFinitePlan(topFallback);
        check(topFallback.getStartY() > 1400f,
                "Top drop target fallback must start in lower viewport for vertical launch");
        check(topFallback.getApexY() < topFallback.getStartY() - 600f,
                "Top drop target fallback must visibly rise");

        // Compact settings preview card (e.g., 450x535 px @ 3x) stays neatly bounded.
        var preview = math.planLaunch(225f, 400f, 110f, 450f, 535f, 3f, 0.4f, false);
        checkFinitePlan(preview);
        check(preview.getApexY() < preview.getStartY() - 120f, "Preview firework must climb");
        check(preview.getApexY() > 40f, "Preview apex keeps upper bloom inside card");
        check(preview.getBurstRadius() >= 90f && preview.getBurstRadius() <= 200f,
                "Preview burst radius scales cleanly to card size: " + preview.getBurstRadius());

        // Bezier endpoints must match start and apex exactly.
        equal(bottom.getStartX(), math.bezierX(bottom, 0f), "Bezier start X");
        equal(bottom.getStartY(), math.bezierY(bottom, 0f), "Bezier start Y");
        equal(bottom.getApexX(), math.bezierX(bottom, 1f), "Bezier apex X");
        equal(bottom.getApexY(), math.bezierY(bottom, 1f), "Bezier apex Y");
    }

    private static void checkFireworkCurves() {
        MxFireworkMath math = MxFireworkMath.INSTANCE;
        equal(0f, math.launchEase(0f), "Launch ease start");
        equal(1f, math.launchEase(1f), "Launch ease end");
        equal(0f, math.dragDisplacement(0f, 3.4f), "Drag start");
        equal(1f, math.dragDisplacement(1f, 3.4f), "Drag end");
        equal(0f, math.launchRecoilOffset(0f, 24f), "Recoil start");
        equal(0f, math.launchRecoilOffset(0.2f, 24f), "Recoil settles before mid-flight");
        check(math.launchRecoilOffset(0.08f, 24f) > 20f, "Recoil dips downward on ignition");

        float prevLaunch = -1f;
        float prevDrag = -1f;
        for (int i = 0; i <= 50; i++) {
            float t = i / 50f;
            float l = math.launchEase(t);
            float d = math.dragDisplacement(t, 3.4f);
            check(l >= prevLaunch && d >= prevDrag, "Curves must be monotonic increasing");
            prevLaunch = l;
            prevDrag = d;
        }
        // Aerodynamic drag decelerates: first quarter covers more than 50% of distance.
        check(math.dragDisplacement(0.25f, 3.4f) > 0.50f,
                "Firework burst must snap outward fast then float");
    }

    private static void checkFireworkColorEnhancement() {
        MxFireworkMath math = MxFireworkMath.INSTANCE;
        int darkBlack = math.enhanceFireworkColor(0xFF0A0A0A);
        check(maxChannel(darkBlack) >= 200, "Dark monochrome icon must lift to luminous spark");
        int pureWhite = math.enhanceFireworkColor(0xFFFFFFFF);
        check(maxChannel(pureWhite) >= 200, "White icon must remain luminous");
        int crimson = math.enhanceFireworkColor(0xFFB71C1C);
        int r = (crimson >> 16) & 0xFF;
        int g = (crimson >> 8) & 0xFF;
        int b = crimson & 0xFF;
        check(r > 210 && r > g + 100 && r > b + 100, "Red icon must preserve vibrant red hue");
        int hot = math.hotCoreColor(crimson, 0.75f);
        check(((hot >> 8) & 0xFF) > g && (hot & 0xFF) > b, "Hot core must brighten toward white");
    }

    private static int maxChannel(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        return Math.max(r, Math.max(g, b));
    }

    private static void checkFinitePlan(MxFireworkMath.LaunchPlan plan) {
        check(Float.isFinite(plan.getStartX()) && Float.isFinite(plan.getStartY())
                && Float.isFinite(plan.getControlX()) && Float.isFinite(plan.getControlY())
                && Float.isFinite(plan.getApexX()) && Float.isFinite(plan.getApexY())
                && Float.isFinite(plan.getBurstRadius()) && plan.getBurstRadius() > 0f,
                "LaunchPlan must contain valid finite coordinates: " + plan);
    }

    private static void equal(float expected, float actual, String message) {
        if (Math.abs(expected - actual) > 0.0001f || !Float.isFinite(actual)) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
