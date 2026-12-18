import com.android.launcher3.mx.effects.CylinderFrame;
import com.android.launcher3.mx.effects.MxPageEffect;
import com.android.launcher3.mx.effects.MxPageTransforms;
import com.android.launcher3.mx.effects.PageTransform;
import com.android.launcher3.mx.effects.PaperCurlFrame;
import com.android.launcher3.mx.effects.SphereLens;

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
        checkCylinder();
        checkSphere();
        checkCarousel();
        checkPaperCurl();
        checkBlinds();
        checkCardShuffle();
        System.out.println(
                "PASS: Cascade, Cylinder, Sphere, Carousel, Paper Curl, Blinds, and Card Shuffle"
                        + " transforms");
    }

    private static void checkCardShuffle() {
        var effect = MxPageEffect.CARD_SHUFFLE;
        if (!"card_shuffle".equals(effect.getKey())
                || MxPageEffect.Companion.fromKey("card_shuffle") != effect) {
            throw new AssertionError("Card Shuffle selection must round-trip through preferences");
        }
        var math = MxPageTransforms.INSTANCE;
        for (float progress : new float[] {-2f, -1f, 1f, 2f}) {
            equal(0f, math.compute(effect, progress, 1080f, 1920f, 1120f).getAlpha(),
                    "Offscreen cards are hidden: " + progress);
        }
        for (int step = 1; step < 100; step++) {
            float progress = step / 100f;
            var top = math.compute(effect, progress, 1080f, 1920f, 1120f);
            var under = math.compute(effect, progress - 1f, 1080f, 1920f, 1120f);
            equal(0f, top.getTranslationX(), "Top card keeps the native slide");
            equal(-14f * progress, top.getRotation(), "Top card swings off counterclockwise");
            equal(1120f * (progress - 1f) * 0.75f, under.getTranslationX(),
                    "Lower card travels a quarter of the swipe");
            equal(14f * 0.4f * (1f - progress), under.getRotation(), "Lower card settles upright");
            equal(1f - progress, top.getAlpha(), "Top card fades out");
            equal(progress, under.getAlpha(), "Lower card fades in");
            equal(1f - 0.12f * progress, top.getScale(), "Top card shrinks away");
            for (var page : new PageTransform[] {top, under}) {
                equal(0f, page.getRotationY(), "Cards stay in the screen plane");
                equal(540f, page.getPivotX(), "Swing around the bottom center");
                equal(1920f, page.getPivotY(), "Swing around the bottom edge");
            }
        }
    }

    private static void checkBlinds() {
        var effect = MxPageEffect.BLINDS;
        if (!"blinds".equals(effect.getKey()) || MxPageEffect.Companion.fromKey("blinds") != effect) {
            throw new AssertionError("Blinds selection must round-trip through preferences");
        }
        var math = MxPageTransforms.INSTANCE;
        for (float progress : new float[] {-2f, -1f, 1f, 2f}) {
            equal(0f, math.compute(effect, progress, 1080f, 1920f, 1120f).getAlpha(),
                    "Blinds hides the other page at " + progress);
        }

        float near = 1f / 1024f;
        for (float p : new float[] {near, 0.18f, 0.36f, 0.5f, 0.64f, 0.82f, 1f - near}) {
            for (float progress : new float[] {p, p - 1f}) {
                var page = math.compute(effect, progress, 1080f, 1920f, 1120f);
                equal(progress * 1120f, page.getTranslationX(),
                        "Blinds cancels the base slide at " + progress);
                equal(1f, page.getAlpha(), "Blinds keeps both layers visible at " + progress);
                for (int count : new int[] {1, 2, 4, 6, 7}) {
                    float previous = 0f;
                    for (int slat = 0; slat < count; slat++) {
                        float local = math.blindsSlatProgress(progress, slat, count);
                        equal(math.blindsSlatProgress(p, slat, count), local, "Shared slat timing");
                        if (!(local >= previous && local <= 1f)) {
                            throw new AssertionError("Rightmost slat must lead at " + progress);
                        }
                        if (count == 1) equal(p, local, "Merged sheet tracks the full gesture");
                        previous = local;
                    }
                }
            }
        }
        float[] gutters = {math.blindsGutter(255, 275), math.blindsGutter(517, 545),
                math.blindsGutter(787, 807)};
        equal(265f, gutters[0], "Split in the common column gap");
        equal(531f, gutters[1], "Account for uneven column positions");
        math.excludeBlindsCutsInside(gutters, 281f, 765f);
        math.excludeBlindsCutsInside(gutters, 61f, 265f);
        if (!Float.isNaN(gutters[1]) || !Float.isNaN(math.blindsGutter(280, 275))) {
            throw new AssertionError("Overlapping cells and widgets must not be split");
        }
        equal(265f, gutters[0], "A cut can meet an item edge without crossing it");
        equal(797f, gutters[2], "Keep the neighboring gap open");
    }

    private static void checkPaperCurl() {
        var effect = MxPageEffect.PAPER_CURL;
        if (!"paper_curl".equals(effect.getKey())
                || MxPageEffect.Companion.fromKey("paper_curl") != effect) {
            throw new AssertionError("Paper Curl selection must round-trip through preferences");
        }
        var math = MxPageTransforms.INSTANCE;
        for (float progress : new float[] {-2f, -1f, -0f, 0f, 1f, 2f, Float.NaN}) {
            if (math.paperCurlFrame(progress) != null) {
                throw new AssertionError("Unexpected curl outside the swipe: " + progress);
            }
            if (Float.isFinite(progress)) {
                var page = math.compute(effect, progress, 1080f, 1920f, 1120f);
                equal(0f, page.getTranslationX(), "Inactive curl does not cancel the slide");
                equal(cylinder(progress).getAlpha(), page.getAlpha(), "Inactive curl visibility");
            }
        }

        // Sample just inside each endpoint as well as across the swipe (no flat dead zone).
        float near = 1f / (1 << 20);
        for (int step = 0; step <= 100; step++) {
            float p = step == 0 ? near : step == 100 ? 1f - near : step / 100f;
            var left = math.paperCurlFrame(p);
            var right = math.paperCurlFrame(p - 1f);
            if (left == null || right == null) {
                throw new AssertionError("Both layers must be active at " + p);
            }
            float envelope = 4f * p * (1f - p);
            for (var frame : new PaperCurlFrame[] {left, right}) {
                equal(1f - p, frame.getHinge(), "Shared hinge at " + p);
                equal(0.15f * envelope, frame.getRadius(), "Shared radius at " + p);
                equal(0.14f * envelope, frame.getSkew(), "Shared skew at " + p);
                equal(envelope, frame.getStrength(), "Shared strength at " + p);
                if (!(frame.getRadius() > 0f && frame.getSkew() > 0f
                        && frame.getStrength() > 0f)) {
                    throw new AssertionError("Curl must start immediately at " + p);
                }
            }
            for (float progress : new float[] {p, p - 1f}) {
                var page = math.compute(effect, progress, 1080f, 1920f, 1120f);
                equal(progress * 1120f, page.getTranslationX(), "Curl cancels the base slide");
                equal(1f, page.getAlpha(), "Both curl layers stay visible during the swipe");
            }
            // CPU reference for the curled sheet and the revealed layer's shared row boundary.
            for (int row = 0; row <= 8; row++) {
                float offset = 0.5f - row / 8f;
                float fold = left.getHinge() + left.getSkew() * offset;
                float revealFold = right.getHinge() + right.getSkew() * offset;
                equal(fold, revealFold, "Shared row fold at " + p + ", row " + row);
                float edge = paperCurlEdge(fold, left.getRadius());
                equal(edge, paperCurlEdge(revealFold, right.getRadius()),
                        "Reveal meets the curled edge at " + p + ", row " + row);
                if (step == 0 || step == 100) {
                    equal(step == 0 ? 1f : 0f, edge, "Continuous flat edge at the handoff");
                }
            }
        }
    }

    private static float paperCurlEdge(float fold, float radius) {
        return fold + radius * (float) Math.sin(Math.min((1f - fold) / radius, Math.PI / 2));
    }

    private static void checkCarousel() {
        var effect = MxPageEffect.CAROUSEL;
        if (MxPageEffect.Companion.fromKey("carousel") != effect) {
            throw new AssertionError("Carousel selection must round-trip through preferences");
        }
        var math = MxPageTransforms.INSTANCE;
        for (float progress : new float[] {-2f, -1f, 0f, 1f, 2f}) {
            if (!math.compute(effect, progress, 1080f, 1920f, 1120f).isIdentity()) {
                throw new AssertionError("Centered and offscreen pages must be flat: " + progress);
            }
        }
        equal(-16f, math.compute(effect, 0.5f, 1080f, 1920f, 1120f).getRotationY(),
                "Mid-swipe tilt stays shallow");
        for (int step = 1; step < 100; step++) {
            float progress = step / 100f;
            var outgoing = math.compute(effect, progress, 1080f, 1920f, 1120f);
            var incoming = math.compute(effect, progress - 1f, 1080f, 1920f, 1120f);
            if (outgoing.getRotationY() >= 0f || outgoing.getRotationY() < -16f) {
                throw new AssertionError("Tilt must start immediately and stay shallow: " + progress);
            }
            equal(-outgoing.getRotationY(), incoming.getRotationY(), "Adjacent pages tilt oppositely");
            for (var page : new PageTransform[] {outgoing, incoming}) {
                equal(0f, page.getTranslationX(), "Keep native scrolling distance");
                equal(1f, page.getScale(), "Keep page scale");
                equal(1f, page.getAlpha(), "Keep icons opaque");
                equal(540f, page.getPivotX(), "Rotate around the horizontal center");
                equal(960f, page.getPivotY(), "Rotate around the vertical center");
            }
        }
    }

    private static PageTransform cylinder(float progress) {
        return MxPageTransforms.INSTANCE.compute(
                MxPageEffect.CYLINDER, progress, 1080f, 1920f, 1120f);
    }

    private static void checkCylinder() {
        if (MxPageEffect.Companion.fromKey("cylinder") != MxPageEffect.CYLINDER) {
            throw new AssertionError("Cylinder selection must round-trip through preferences");
        }
        for (float progress : new float[] {-0.75f, -0.5f, 0.25f, 0.5f, 0.75f}) {
            PageTransform page = cylinder(progress);
            equal(progress * 1120f, page.getTranslationX(), "Shared viewport cancels page slide");
            equal(0f, page.getRotationY(), "Do not rotate the whole page as a flat card");
            equal(1f, page.getScale(), "Depth comes from the projected layer");
        }
        var math = MxPageTransforms.INSTANCE;
        float flat = 1f / 32f;
        // By 10% of a swipe, the old curve was still entirely flat.
        for (float progress : new float[] {0.1f, -0.1f, 0.9f, -0.9f}) {
            var frame = math.cylinderFrame(progress);
            if (frame == null || frame.getBend() < 0.14f) {
                throw new AssertionError("Cylinder must visibly start early: " + progress);
            }
        }
        equal(1f, math.cylinderFrame(0.5f).getBend(), "Keep full midpoint bend");
        for (int step = 1; step < 100; step++) {
            float progress = step / 100f;
            var left = math.cylinderFrame(progress);
            var right = math.cylinderFrame(progress - 1f);
            if (progress <= flat || progress >= 1f - flat) {
                if (left != null || right != null || !cylinder(progress).isIdentity()
                        || !cylinder(progress - 1f).isIdentity()) {
                    throw new AssertionError("Keep native paging at the start and end: " + progress);
                }
                continue;
            }
            if (left == null || right == null) {
                throw new AssertionError("Both pages must curve together: " + progress);
            }
            var reverseLeft = math.cylinderFrame(-progress);
            var reverseRight = math.cylinderFrame(1f - progress);
            equal(left.getHalfAngle(), right.getHalfAngle(), "Shared curvature");
            equal(left.getDepth(), right.getDepth(), "Shared camera depth");
            equal(left.getEdgeProjection(), right.getEdgeProjection(), "Shared screen projection");
            equal(left.getPageBoundary(), right.getPageBoundary(), "Shared page boundary");
            equal(left.getBend(), reverseLeft.getBend(), "Same bend in reverse");
            equal(-left.getPageBoundary(), reverseLeft.getPageBoundary(), "Mirrored boundary");
            equal(reverseLeft.getPageBoundary(), reverseRight.getPageBoundary(),
                    "Shared reverse page boundary");
            double d = left.getDepth();
            double previousX = -2.0;
            for (int column = -20; column <= 20; column++) {
                double angle = left.getHalfAngle() * column / 20.0;
                double cameraScale = 1.0 + d * (1.0 - Math.cos(angle));
                double x = Math.sin(angle) / cameraScale;
                double t = x / (1.0 + Math.sqrt(1.0 - (1.0 + 2.0 * d) * x * x));
                equal((float) angle, (float) (2.0 * Math.atan(t)), "GPU inverse front-arc mapping");
                if (x <= previousX) throw new AssertionError("Projected pixels must not fold");
                previousX = x;
            }
        }
        // A nonzero page gap must not rescale the content when switching the shader on or off.
        float nearFlat = flat + 1f / 1024f;
        for (float progress : new float[] {nearFlat, nearFlat - 1f, 1f - nearFlat, -nearFlat}) {
            var frame = math.cylinderFrame(progress);
            if (frame.getBend() > 0.0001f) throw new AssertionError("Abrupt curvature handoff");
            for (double x : new double[] {-540, -270, 0, 270, 540}) {
                double projected = 2.0 * x / 1120 * frame.getEdgeProjection();
                double t = projected / (1.0 + Math.sqrt(
                        1.0 - (1.0 + 2.0 * frame.getDepth()) * projected * projected));
                double sourceX = 540 + 1120 * (progress + Math.atan(t) / frame.getHalfAngle());
                if (Math.abs(sourceX - (540 + x + progress * 1120)) > 0.05) {
                    throw new AssertionError("Subpixel handoff must preserve page width");
                }
            }
        }
        for (float progress : new float[] {0f, flat, -flat, 1f - flat, flat - 1f, 1f, -1f, Float.NaN}) {
            if (math.cylinderFrame(progress) != null) {
                throw new AssertionError("Unexpected surface outside transition: " + progress);
            }
        }
        equal(0f, cylinder(1f).getAlpha(), "Side page must be hidden");
        equal(0f, cylinder(2f).getAlpha(), "Offscreen page must stay hidden");
        equal(0f, cylinder(-2f).getAlpha(), "Offscreen page must stay hidden in reverse");
    }

    private static void checkSphere() {
        if (!"sphere".equals(MxPageEffect.SPHERE.getKey())
                || MxPageEffect.Companion.fromKey("sphere") != MxPageEffect.SPHERE) {
            throw new AssertionError("Sphere selection must round-trip through preferences");
        }
        var math = MxPageTransforms.INSTANCE;
        float flat = 1f / 32f;
        float nearFlat = flat + 1f / 1024f;
        for (float direction : new float[] {-1f, 1f}) {
            for (float distance : new float[] {
                    0f, flat, nearFlat, 0.25f, 0.5f, 0.75f, 1f - nearFlat, 1f - flat, 1f, 2f}) {
                float progress = direction * distance;
                var page = math.compute(MxPageEffect.SPHERE, progress, 1080f, 1920f, 1120f);
                boolean active = math.cylinderFrame(progress) != null;
                equal(active ? progress * 1120f : 0f, page.getTranslationX(),
                        "Sphere cancels the page slide only with a shared frame: " + progress);
                equal(distance < 1f ? 1f : 0f, page.getAlpha(), "Sphere visibility: " + progress);
                equal(0f, page.getRotationY(), "Sphere does not rotate the page layer in Y");
                equal(0f, page.getRotation(), "Sphere does not rotate the page layer in plane");
                equal(1f, page.getScale(), "Sphere depth comes from the projected layer");
            }
        }

        // CPU reference: forward-project an off-axis point, then recover its texture coordinates.
        for (float[] size : new float[][] {{1080f, 1920f, 1120f}, {1920f, 1080f, 1960f}}) {
            for (float progress : new float[] {0.4f, 0.5f, 0.6f, -0.4f, -0.5f, -0.6f}) {
                var frame = math.cylinderFrame(progress);
                var lens = math.sphereLens(frame, size[0], size[1], size[2]);
                float expectedRadius = Math.min(size[0], size[1]) / 2f;
                equal(expectedRadius, lens.getRadiusX(), "Sphere fits the shorter side");
                equal(lens.getRadiusX(), lens.getRadiusY(), "Circular silhouette in pixels");
                equal(1f, (1f + 2f * frame.getDepth()) * lens.getEdgeProjection()
                        * lens.getEdgeProjection(), "Silhouette reaches the sphere limb");
                equal(frame.getDepth() / (1f + frame.getDepth()),
                        (float) Math.cos(lens.getLatitudeLimit()), "Do not clip the poles early");
            }
        }

        var frame = math.cylinderFrame(0.5f);
        var lens = math.sphereLens(frame, 1080f, 1920f, 1120f);
        double halfAngle = frame.getHalfAngle();
        double longitude = -0.45 * halfAngle;
        double latitude = 0.6 * lens.getLatitudeLimit();
        double cosLatitude = Math.cos(latitude);
        double z = cosLatitude * Math.cos(longitude);
        double scale = (1.0 + frame.getDepth() * (1.0 - z)) * lens.getEdgeProjection();
        double dx = lens.getRadiusX() * cosLatitude * Math.sin(longitude) / scale;
        double dy = lens.getRadiusY() * Math.sin(latitude) / scale;
        double[] uv = sphereUv(dx, dy, frame, lens);
        equal(-0.45f, (float) uv[0], "Sphere inverse recovers normalized longitude");
        equal(0.6f, (float) uv[1], "Sphere inverse recovers normalized latitude");

        for (float progress : new float[] {nearFlat, 1f - nearFlat, -nearFlat, nearFlat - 1f}) {
            frame = math.cylinderFrame(progress);
            lens = math.sphereLens(frame, 1080f, 1920f, 1120f);
            uv = sphereUv(540.0, -960.0, frame, lens);
            equal(540f / 560f, (float) uv[0], "Flat handoff preserves X including the page gap");
            equal(-1f, (float) uv[1], "Flat handoff preserves Y");
        }
    }

    private static double[] sphereUv(double dx, double dy, CylinderFrame frame, SphereLens lens) {
        double x = (dx / lens.getRadiusX()) * lens.getEdgeProjection();
        double y = (dy / lens.getRadiusY()) * lens.getEdgeProjection();
        double disc = 1.0 - (1.0 + 2.0 * frame.getDepth()) * (x * x + y * y);
        double divisor = 1.0 + Math.sqrt(disc);
        double tx = x / divisor;
        double ty = y / divisor;
        double tangentSquared = tx * tx + ty * ty;
        return new double[] {
                Math.atan2(2.0 * tx, 1.0 - tangentSquared) / frame.getHalfAngle(),
                Math.asin(2.0 * ty / (1.0 + tangentSquared)) / lens.getLatitudeLimit(),
        };
    }
}
