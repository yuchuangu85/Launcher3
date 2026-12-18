package com.android.launcher3.mx.grid

import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.InvariantDeviceProfile.TYPE_PHONE
import com.android.launcher3.InvariantDeviceProfile.TYPE_TABLET
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.model.DeviceGridState

/**
 * User-chosen workspace rows and columns, applied on top of the phone or tablet grid.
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
    private const val TABLET_DB_FILE_PREFIX = "launcher_mx_tablet_"

    /** "columns,rows", or empty to use the predefined grid. */
    @JvmField val GRID_SIZE = LauncherPrefs.backedUpItem("mx_grid_size", "")
    @JvmField val TABLET_GRID_SIZE = LauncherPrefs.backedUpItem("mx_tablet_grid_size", "")

    data class GridSize(val columns: Int, val rows: Int)

    /** Predefined grid size before the custom size was applied; null until the grid is loaded. */
    @Volatile
    var baseSize: GridSize? = null
        private set

    fun supports(idp: InvariantDeviceProfile): Boolean =
        (idp.deviceType == TYPE_PHONE || idp.deviceType == TYPE_TABLET) && !idp.isFixedLandscape

    private fun gridPref(deviceType: Int) = if (deviceType == TYPE_TABLET) TABLET_GRID_SIZE else GRID_SIZE

    private fun customDbFile(deviceType: Int, columns: Int, rows: Int): String {
        val prefix = if (deviceType == TYPE_TABLET) TABLET_DB_FILE_PREFIX else DB_FILE_PREFIX
        return "${prefix}${columns}_by_${rows}.db"
    }

    /** Stores [size]; a size equal to the predefined grid clears the override. */
    fun write(prefs: LauncherPrefs, deviceType: Int, size: GridSize) {
        val value = if (size == baseSize) "" else "${size.columns},${size.rows}"
        prefs.put(gridPref(deviceType) to value)
    }

    /** Applies the stored size to [idp]. Called after the predefined grid is loaded. */
    @JvmStatic
    fun applyOverride(idp: InvariantDeviceProfile, prefs: LauncherPrefs) {
        if (!supports(idp)) {
            baseSize = null
            return
        }
        val base = GridSize(idp.numColumns, idp.numRows)
        baseSize = base
        val size = parse(prefs.get(gridPref(idp.deviceType))) ?: return
        if (size == base) return

        val searchSpansAllColumns = idp.numSearchContainerColumns == idp.numColumns
        idp.numColumns = size.columns
        idp.numRows = size.rows
        idp.numShownHotseatIcons = size.columns
        idp.numDatabaseHotseatIcons = size.columns
        idp.displayOptionSpec = idp.displayOptionSpec.copy(numShownHotseatIcons = size.columns)
        idp.numSearchContainerColumns =
            if (searchSpansAllColumns) size.columns
            else minOf(idp.numSearchContainerColumns, size.columns)
        idp.dbFile = customDbFile(idp.deviceType, size.columns, size.rows)
    }

    /** Allows same-device-type moves between a stock grid and a custom grid. */
    @JvmStatic
    fun canMigrate(src: DeviceGridState, dest: DeviceGridState): Boolean =
        src.deviceType == dest.deviceType && when (dest.deviceType) {
            TYPE_PHONE, TYPE_TABLET -> isCustomDb(src) || isCustomDb(dest)
            else -> false
        }

    private fun isCustomDb(state: DeviceGridState): Boolean =
        state.columns in MIN_COLUMNS..MAX_COLUMNS && state.rows in MIN_ROWS..MAX_ROWS &&
            state.dbFile == customDbFile(state.deviceType, state.columns, state.rows)

    @JvmStatic
    fun involvesTabletCustomGrid(src: DeviceGridState, dest: DeviceGridState): Boolean =
        src.dbFile?.startsWith(TABLET_DB_FILE_PREFIX) == true ||
            dest.dbFile?.startsWith(TABLET_DB_FILE_PREFIX) == true

    private fun parse(value: String?): GridSize? {
        val parts = value?.split(',') ?: return null
        if (parts.size != 2) return null
        val columns = parts[0].trim().toIntOrNull() ?: return null
        val rows = parts[1].trim().toIntOrNull() ?: return null
        if (columns !in MIN_COLUMNS..MAX_COLUMNS || rows !in MIN_ROWS..MAX_ROWS) return null
        return GridSize(columns, rows)
    }
}
