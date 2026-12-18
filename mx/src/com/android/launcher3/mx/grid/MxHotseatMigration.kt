package com.android.launcher3.mx.grid

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.android.launcher3.LauncherSettings.Favorites.CELLX
import com.android.launcher3.LauncherSettings.Favorites.CELLY
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT
import com.android.launcher3.LauncherSettings.Favorites.SCREEN
import com.android.launcher3.LauncherSettings.Favorites._ID
import com.android.launcher3.model.DeviceGridState

object MxHotseatMigration {
    /** Run inside the migration transaction, before loading favorites. */
    @JvmStatic
    fun moveOverflowToWorkspace(db: SQLiteDatabase, table: String, destination: DeviceGridState) {
        val ids = db.query(
            table, arrayOf(_ID), "$CONTAINER = ? AND $SCREEN >= ?",
            arrayOf(CONTAINER_HOTSEAT.toString(), destination.numHotseat.toString()),
            null, null, "$SCREEN, $_ID",
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getInt(0)) }
        }
        if (ids.isEmpty()) return

        val columns = destination.columns
        val rows = destination.rows
        check(columns > 0 && rows > 0 && destination.numHotseat > 0)
        val firstExtraScreen = db.rawQuery(
            "SELECT MAX($SCREEN) FROM $table WHERE $CONTAINER = ?",
            arrayOf(CONTAINER_DESKTOP.toString()),
        ).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0).coerceAtLeast(0) + 1
        }
        val itemsPerScreen = columns * rows
        // Keep the row IDs so folders and any nested items keep their container references.
        ids.forEachIndexed { index, id ->
            val slot = index % itemsPerScreen
            val values = ContentValues().apply {
                put(CONTAINER, CONTAINER_DESKTOP)
                put(SCREEN, firstExtraScreen + index / itemsPerScreen)
                put(CELLX, slot % columns)
                put(CELLY, slot / columns)
            }
            check(db.update(table, values, "$_ID = ?", arrayOf(id.toString())) == 1)
        }
    }
}
