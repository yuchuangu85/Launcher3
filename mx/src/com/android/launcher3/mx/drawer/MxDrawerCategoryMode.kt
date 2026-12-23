package com.android.launcher3.mx.drawer

import android.content.Context
import androidx.annotation.StringRes
import com.android.launcher3.ConstantItem
import com.android.launcher3.EncryptionType
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R

/** Grouping mode for the app drawer: default ungrouped list plus alphabetical and category views. */
enum class MxDrawerCategoryMode(
    val key: String,
    @StringRes val labelRes: Int,
    @StringRes val summaryRes: Int,
) {
    NONE(
        key = "none",
        labelRes = R.string.mx_drawer_category_none,
        summaryRes = R.string.mx_drawer_category_none_summary,
    ),
    ALPHABETICAL(
        key = "alphabetical",
        labelRes = R.string.mx_drawer_category_alphabetical,
        summaryRes = R.string.mx_drawer_category_alphabetical_summary,
    ),
    APP_CATEGORY(
        key = "app_category",
        labelRes = R.string.mx_drawer_category_app_type,
        summaryRes = R.string.mx_drawer_category_app_type_summary,
    );

    companion object {
        @JvmField
        val PREF: ConstantItem<String> = ConstantItem(
            sharedPrefKey = "mx_drawer_category_mode",
            isBackedUp = true,
            defaultValue = NONE.key,
            encryptionType = EncryptionType.ENCRYPTED,
            type = String::class.java,
        )

        @JvmStatic
        fun fromKey(key: String?): MxDrawerCategoryMode {
            if (key.isNullOrEmpty()) return NONE
            return entries.firstOrNull { it.key == key } ?: NONE
        }

        @JvmStatic
        fun get(context: Context): MxDrawerCategoryMode =
            fromKey(LauncherPrefs.get(context).get(PREF))
    }
}
