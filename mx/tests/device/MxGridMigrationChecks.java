package com.android.launcher3.mx.tests;

import static com.android.launcher3.InvariantDeviceProfile.TYPE_PHONE;
import static com.android.launcher3.InvariantDeviceProfile.TYPE_TABLET;
import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP;
import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT;

import android.database.sqlite.SQLiteDatabase;

import com.android.launcher3.LauncherSettings.Favorites;
import com.android.launcher3.model.DeviceGridState;
import com.android.launcher3.mx.grid.MxGridSettings;
import com.android.launcher3.mx.grid.MxHotseatMigration;

final class MxGridMigrationChecks {
    static void run() {
        var tablet = new DeviceGridState(6, 5, 6, TYPE_TABLET, "launcher_6_by_5.db", 0);
        var customTablet = new DeviceGridState(7, 5, 6, TYPE_TABLET,
                "launcher_mx_tablet_7_by_5.db", 0);
        var anotherTablet = new DeviceGridState(7, 6, 6, TYPE_TABLET,
                "launcher_mx_tablet_7_by_6.db", 0);
        var smallerTabletDock = new DeviceGridState(5, 5, 5, TYPE_TABLET,
                "launcher_mx_tablet_5_by_5.db", 0);
        var wrongSize = new DeviceGridState(7, 6, 6, TYPE_TABLET,
                "launcher_mx_tablet_7_by_5.db", 0);
        var phone = new DeviceGridState(5, 5, 5, TYPE_PHONE, "launcher_5_by_5.db", 0);
        var customPhone = new DeviceGridState(7, 5, 5, TYPE_PHONE, "launcher_mx_7_by_5.db", 0);

        check(true, tablet, customTablet);
        check(true, customTablet, tablet);
        check(true, customTablet, anotherTablet);
        check(true, tablet, smallerTabletDock);
        check(false, tablet, wrongSize);
        check(false, customPhone, customTablet);
        check(false, customTablet, phone);
        check(true, phone, customPhone);
        check(true, customPhone, phone);
        checkLegacyHotseatOverflow();
    }

    private static void checkLegacyHotseatOverflow() {
        var destination = new DeviceGridState(4, 5, 4, TYPE_PHONE, "launcher_mx_4_by_5.db", 0);
        try (var db = SQLiteDatabase.create(null)) {
            Favorites.addTableToDb(db, 0L, false);
            addItem(db, 1, CONTAINER_HOTSEAT, 3);
            addItem(db, 2, CONTAINER_HOTSEAT, 4);
            addItem(db, 3, 2, 0); // Child of the overflow item.
            addItem(db, 4, CONTAINER_DESKTOP, 2);

            db.beginTransaction();
            try {
                MxHotseatMigration.moveOverflowToWorkspace(db, Favorites.TABLE_NAME, destination);
            } finally {
                db.endTransaction(); // Roll back the uncommitted move.
            }
            checkLocation(db, 2, CONTAINER_HOTSEAT, 4);

            for (int i = 0; i < 2; i++) {
                db.beginTransaction();
                try {
                    MxHotseatMigration.moveOverflowToWorkspace(db, Favorites.TABLE_NAME, destination);
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
                checkLocation(db, 1, CONTAINER_HOTSEAT, 3);
                checkLocation(db, 2, CONTAINER_DESKTOP, 3);
                checkLocation(db, 3, 2, 0);
                checkLocation(db, 4, CONTAINER_DESKTOP, 2);
            }
        }
    }

    private static void addItem(SQLiteDatabase db, int id, int container, int screen) {
        db.execSQL("INSERT INTO favorites (_id, container, screen) VALUES (?, ?, ?)",
                new Object[] {id, container, screen});
    }

    private static void checkLocation(SQLiteDatabase db, int id, int container, int screen) {
        try (var row = db.rawQuery("SELECT container, screen FROM favorites WHERE _id = ?",
                new String[] {Integer.toString(id)})) {
            if (!row.moveToFirst() || row.getInt(0) != container || row.getInt(1) != screen) {
                throw new AssertionError("Unexpected placement for item " + id);
            }
        }
    }

    private static void check(boolean expected, DeviceGridState from, DeviceGridState to) {
        if (MxGridSettings.canMigrate(from, to) != expected) {
            throw new AssertionError("Expected migration allowed=" + expected + ": " + from + " → " + to);
        }
    }
}
