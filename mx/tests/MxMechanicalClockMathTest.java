import com.android.launcher3.mx.widget.MxMechanicalClockMath;

/** Dependency-free JVM checks for mechanical watch kinematics and escapement math. */
class MxMechanicalClockMathTest {
    public static void main(String[] args) {
        checkMechanicalBeatSeconds();
        checkBalanceWheelAndHairspring();
        checkGearMeshingRatios();
        checkHandAngles();
        checkPowerReserveMapping();
        checkMoonPhaseProgress();
        System.out.println("PASS: mechanical beat sweep, balance wheel, gear ratios, hands, power reserve, and moon phase");
    }

    private static void checkMechanicalBeatSeconds() {
        float s0 = MxMechanicalClockMath.mechanicalBeatSeconds(0, 0, 8);
        float sMid = MxMechanicalClockMath.mechanicalBeatSeconds(30, 500, 8);
        float sEnd = MxMechanicalClockMath.mechanicalBeatSeconds(59, 999, 8);
        check(s0 >= 0f && s0 < 0.2f, "Expected s0 near 0, got " + s0);
        check(Math.abs(sMid - 30.5f) < 0.15f, "Expected sMid near 30.5, got " + sMid);
        check(sEnd >= 0f && sEnd < 60f, "Seconds must stay within [0, 60), got " + sEnd);

        // Verify 8 distinct beats inside a single second.
        float prev = MxMechanicalClockMath.mechanicalBeatSeconds(10, 0, 8);
        for (int b = 1; b < 8; b++) {
            float cur = MxMechanicalClockMath.mechanicalBeatSeconds(10, b * 125, 8);
            check(cur > prev, "Beat " + b + " must advance forward: " + prev + " -> " + cur);
            prev = cur;
        }
    }

    private static void checkBalanceWheelAndHairspring() {
        double amp = 135.0;
        for (long t = 0; t <= 1000; t += 25) {
            float angle = MxMechanicalClockMath.balanceWheelAngleDeg(t, 4.0, amp);
            check(angle >= -amp - 0.01 && angle <= amp + 0.01,
                    "Balance wheel angle out of bounds: " + angle);
            float breath = MxMechanicalClockMath.hairspringBreathFactor(angle, amp);
            check(breath >= 0.83f && breath <= 1.17f,
                    "Hairspring breath factor out of bounds: " + breath);
        }
    }

    private static void checkGearMeshingRatios() {
        float driver = MxMechanicalClockMath.gearAngleDeg(15000L, 1.0, 24, 24, 0.0);
        float driven = MxMechanicalClockMath.gearAngleDeg(15000L, 1.0, 24, 12, 0.0);
        check(Math.abs(driver - (-90f)) < 0.01f, "Expected driver -90 deg, got " + driver);
        check(Math.abs(driven - (-180f)) < 0.01f, "Expected driven -180 deg (2x speed), got " + driven);
    }

    private static void checkHandAngles() {
        float h = MxMechanicalClockMath.hourHandAngleDeg(3, 0, 0);
        float m = MxMechanicalClockMath.minuteHandAngleDeg(15, 0f);
        float s = MxMechanicalClockMath.secondHandAngleDeg(45f);
        check(Math.abs(h - 90f) < 0.01f, "3:00 hour hand must be 90 deg, got " + h);
        check(Math.abs(m - 90f) < 0.01f, "15m minute hand must be 90 deg, got " + m);
        check(Math.abs(s - 270f) < 0.01f, "45s second hand must be 270 deg, got " + s);
    }

    private static void checkPowerReserveMapping() {
        float empty = MxMechanicalClockMath.powerReserveAngleDeg(0, -120f, 120f);
        float half = MxMechanicalClockMath.powerReserveAngleDeg(50, -120f, 120f);
        float full = MxMechanicalClockMath.powerReserveAngleDeg(100, -120f, 120f);
        float clamped = MxMechanicalClockMath.powerReserveAngleDeg(150, -120f, 120f);
        check(Math.abs(empty - (-120f)) < 0.01f, "0% reserve must map to -120 deg");
        check(Math.abs(half) < 0.01f, "50% reserve must map to 0 deg");
        check(Math.abs(full - 120f) < 0.01f, "100% reserve must map to +120 deg");
        check(Math.abs(clamped - 120f) < 0.01f, "150% reserve must clamp to +120 deg");
    }

    private static void checkMoonPhaseProgress() {
        long knownNewMoonMs = 947_182_440_000L;
        long halfSynodicMs = Math.round(29.53058867 * 86_400_000.0 * 0.5);
        float newMoon = MxMechanicalClockMath.moonPhaseProgress(knownNewMoonMs);
        float fullMoon = MxMechanicalClockMath.moonPhaseProgress(knownNewMoonMs + halfSynodicMs);
        float beforeEpoch = MxMechanicalClockMath.moonPhaseProgress(knownNewMoonMs - halfSynodicMs);
        check(newMoon < 0.01f, "Expected new moon near 0, got " + newMoon);
        check(Math.abs(fullMoon - 0.5f) < 0.01f, "Expected full moon near 0.5, got " + fullMoon);
        check(beforeEpoch >= 0f && beforeEpoch < 1f, "Moon phase must stay in [0, 1), got " + beforeEpoch);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
