package com.android.launcher3.mx.settings

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import com.android.launcher3.settings.SettingsActivity
import com.android.launcher3.settings.SettingsActivity.EXTRA_FRAGMENT_ARGS
import com.android.launcher3.settings.SettingsActivity.HOME_SEARCH_BAR_SETTINGS
import com.android.launcher3.settings.SettingsUtils.EXTRA_FRAGMENT_ROOT_KEY

/**
 * Compose home settings that replace [SettingsActivity] as the APPLICATION_PREFERENCES entry.
 *
 * Requests for preference sub-screens this page does not show are forwarded to the old activity,
 * which stays declared without an intent filter.
 */
class MxSettingsActivity : ComponentActivity() {

    /** Bumped on every resume so the page re-reads state changed in other apps. */
    private val resumeCount = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && shouldForward(intent)) {
            startActivity(Intent(intent).setClass(this, SettingsActivity::class.java))
            finish()
            return
        }
        enableEdgeToEdge()
        setContent {
            MxSettingsTheme {
                MxSettingsScreen(
                    activity = this,
                    resumeCount = resumeCount.intValue,
                    onBack = ::finish,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeCount.intValue++
    }

    private fun shouldForward(intent: Intent): Boolean {
        if (intent.hasExtra(EXTRA_FRAGMENT_ARGS)) return true
        val root = intent.getStringExtra(EXTRA_FRAGMENT_ROOT_KEY)
        return !root.isNullOrEmpty() && root != HOME_SEARCH_BAR_SETTINGS
    }
}
