package com.android.launcher3.mx.grid

import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.InvariantDeviceProfile.TYPE_PHONE
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.model.DeviceGridState

/**
 * User-chosen workspace rows and columns, applied on top of the predefined phone grid.
 *
 * A custom size gets its own database file so the upstream grid migration moves items into the
 * new size instead of dropping the ones that no longer fit.
 */
object MxGridSettings {

    const val MIN_COLUMNS = 3
    const val MAX_COLUMNS = 7
    const val MIN_ROWS = 3
    const val MAX_ROWS = 8

    private const val DB_FILE_PREFIX = "launcher_mx_"

    /** "columns,rows", or empty to use the predefined grid. */
    @JvmField val GRID_SIZE = LauncherPrefs.backedUpItem("mx_grid_size", "")

    data class GridSize(val columns: Int, val rows: Int)

    /** Predefined grid size before the custom size was applied; null until the grid is loaded. */
    @Volatile
    var baseSize: GridSize? = null
        private set

    fun read(prefs: LauncherPrefs): GridSize? = parse(prefs.get(GRID_SIZE))

    /** Stores [size]; a size equal to the predefined grid clears the override. */
    fun write(prefs: LauncherPrefs, size: GridSize) {
        val value = if (size == baseSize) "" else "${size.columns},${size.rows}"
        prefs.put(GRID_SIZE to value)
    }

    fun clear(prefs: LauncherPrefs) {
        prefs.put(GRID_SIZE to "")
    }

    /** Applies the stored size to [idp]. Called after the predefined grid is loaded. */
    @JvmStatic
    fun applyOverride(idp: InvariantDeviceProfile, prefs: LauncherPrefs) {
        if (idp.deviceType != TYPE_PHONE || idp.isFixedLandscape) return
        val base = GridSize(idp.numColumns, idp.numRows)
        baseSize = base
        val size = read(prefs) ?: return
        if (size == base) return

        val searchSpansAllColumns = idp.numSearchContainerColumns == idp.numColumns
        idp.numColumns = size.columns
        idp.numRows = size.rows
        idp.numSearchContainerColumns =
            if (searchSpansAllColumns) size.columns
            else minOf(idp.numSearchContainerColumns, size.columns)
        idp.dbFile = "$DB_FILE_PREFIX${size.columns}_by_${size.rows}.db"
    }

    /** Allows phone grid migrations into or out of a custom size, which upstream does not list. */
    @JvmStatic
    fun canMigrate(src: DeviceGridState, dest: DeviceGridState): Boolean =
        src.deviceType == TYPE_PHONE &&
            dest.deviceType == TYPE_PHONE &&
            (isCustomDb(src.dbFile) || isCustomDb(dest.dbFile))

    private fun isCustomDb(dbFile: String?) = dbFile?.startsWith(DB_FILE_PREFIX) == true

    private fun parse(value: String?): GridSize? {
        val parts = value?.split(',') ?: return null
        if (parts.size != 2) return null
        val columns = parts[0].trim().toIntOrNull() ?: return null
        val rows = parts[1].trim().toIntOrNull() ?: return null
        if (columns !in MIN_COLUMNS..MAX_COLUMNS || rows !in MIN_ROWS..MAX_ROWS) return null
        return GridSize(columns, rows)
    }
}
