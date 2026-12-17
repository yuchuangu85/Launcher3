import com.android.launcher3.mx.effects.MxPageEffect;
import com.android.launcher3.mx.effects.MxPageTransforms;
import com.android.launcher3.mx.effects.PageTransform;

/** Dependency-free JVM regression checks; run against the Gradle-compiled effect classes. */
class MxPageTransformsTest {
    private static PageTransform cascade(float progress) {
        return MxPageTransforms.INSTANCE.compute(
                MxPageEffect.CASCADE, progress, 1080f, 1920f, 1120f);
    }

    private static void equal(float expected, float actual, String message) {
        if (Math.abs(expected - actual) > 0.00001f || !Float.isFinite(actual)) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }

    public static void main(String[] args) {
        for (float progress : new float[] {1f, 1.01f, 2f}) {
            equal(0f, cascade(progress).getAlpha(), "Covered page must be fully hidden");
        }
        for (float progress : new float[] {-2f, -1f, -0.5f, 0f}) {
            if (!cascade(progress).isIdentity()) {
                throw new AssertionError("Incoming/centered page must retain its base slide");
            }
        }
        // Sample both swipe directions, including endpoints, to guard against a visibility jump.
        for (int step = 0; step <= 100; step++) {
            float progress = step / 100f;
            PageTransform transform = cascade(progress);
            equal(1f - progress, transform.getAlpha(), "Forward fade");
            equal(1120f * progress, transform.getTranslationX(), "Stationary outgoing page");
            equal(1f - 0.2f * progress, transform.getScale(), "Cascade scale");
            equal(progress, cascade(1f - progress).getAlpha(), "Reverse fade");
        }
        for (MxPageEffect effect : MxPageEffect.values()) {
            if (!MxPageTransforms.INSTANCE.compute(effect, 0f, 1080f, 1920f, 1120f)
                    .isIdentity()) {
                throw new AssertionError("Centered page must reset for " + effect);
            }
        }
        System.out.println("PASS: Cascade visibility, forward/reverse fade, scale, and center reset");
    }
}
