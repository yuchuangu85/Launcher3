package com.android.launcher3.mx.tests;

import static com.android.launcher3.InvariantDeviceProfile.TYPE_PHONE;
import static com.android.launcher3.InvariantDeviceProfile.TYPE_TABLET;

import com.android.launcher3.model.DeviceGridState;
import com.android.launcher3.mx.grid.MxGridSettings;

final class MxGridMigrationChecks {
    static void run() {
        var tablet = new DeviceGridState(6, 5, 6, TYPE_TABLET, "launcher_6_by_5.db", 0);
        var customTablet = new DeviceGridState(7, 5, 6, TYPE_TABLET,
                "launcher_mx_tablet_7_by_5.db", 0);
        var anotherTablet = new DeviceGridState(7, 6, 6, TYPE_TABLET,
                "launcher_mx_tablet_7_by_6.db", 0);
        var wrongHotseat = new DeviceGridState(7, 5, 5, TYPE_TABLET,
                "launcher_mx_tablet_7_by_5.db", 0);
        var wrongSize = new DeviceGridState(7, 6, 6, TYPE_TABLET,
                "launcher_mx_tablet_7_by_5.db", 0);
        var phone = new DeviceGridState(5, 5, 5, TYPE_PHONE, "launcher_5_by_5.db", 0);
        var customPhone = new DeviceGridState(7, 5, 5, TYPE_PHONE, "launcher_mx_7_by_5.db", 0);

        check(true, tablet, customTablet);
        check(true, customTablet, tablet);
        check(true, customTablet, anotherTablet);
        check(false, tablet, wrongHotseat);
        check(false, tablet, wrongSize);
        check(false, customPhone, customTablet);
        check(false, customTablet, phone);
        check(true, phone, customPhone);
        check(true, customPhone, phone);
    }

    private static void check(boolean expected, DeviceGridState from, DeviceGridState to) {
        if (MxGridSettings.canMigrate(from, to) != expected) {
            throw new AssertionError("Expected migration allowed=" + expected + ": " + from + " → " + to);
        }
    }
}
