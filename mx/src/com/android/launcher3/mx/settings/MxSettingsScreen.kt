package com.android.launcher3.mx.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.launcher3.R
import com.android.launcher3.mx.icons.MxIconShapes

/** Root of the MX settings page; switches between the main list and the grid editor. */
@Composable
fun MxSettingsScreen(activity: Activity, resumeCount: Int, onBack: () -> Unit) {
    val repo = remember(activity) { MxSettingsRepository(activity) }
    var route by rememberSaveable { mutableStateOf(ROUTE_MAIN) }
    val backToMain = { route = ROUTE_MAIN }

    when (route) {
        ROUTE_GRID -> {
            BackHandler(onBack = backToMain)
            MxGridScreen(repo = repo, onBack = backToMain)
        }
        ROUTE_PAGE_EFFECT -> {
            BackHandler(onBack = backToMain)
            MxPageEffectScreen(repo = repo, onBack = backToMain)
        }
        ROUTE_REMOVAL_EFFECT -> {
            BackHandler(onBack = backToMain)
            MxRemovalEffectScreen(repo = repo, onBack = backToMain)
        }
        ROUTE_ICON_SHAPE -> {
            BackHandler(onBack = backToMain)
            MxIconShapeScreen(repo = repo, onBack = backToMain)
        }
        ROUTE_ICON_SIZE -> {
            BackHandler(onBack = backToMain)
            MxIconSizeScreen(repo = repo, onBack = backToMain)
        }
        ROUTE_FOLDER_STYLE -> {
            BackHandler(onBack = backToMain)
            MxFolderStyleScreen(repo = repo, onBack = backToMain)
        }
        ROUTE_FOLDER_OPEN_MODE -> {
            BackHandler(onBack = backToMain)
            var selectedMode by remember(repo) { mutableStateOf(repo.folderOpenMode) }
            FolderOpenModePicker(
                selectedMode = selectedMode,
                onModeSelected = {
                    if (it != selectedMode) {
                        repo.folderOpenMode = it
                        selectedMode = it
                    }
                },
                onBack = backToMain,
            )
        }
        ROUTE_FOLDER_GLASS -> {
            BackHandler(onBack = backToMain)
            MxFolderGlassScreen(repo = repo, onBack = backToMain)
        }
        ROUTE_DRAWER_CATEGORY -> {
            BackHandler(onBack = backToMain)
            MxDrawerCategoryScreen(repo = repo, onBack = backToMain)
        }
        ROUTE_DRAWER_BLUR -> {
            BackHandler(onBack = backToMain)
            MxDrawerBlurScreen(repo = repo, onBack = backToMain)
        }
        else -> MainSettings(
            activity = activity,
            repo = repo,
            resumeCount = resumeCount,
            onOpenGrid = { route = ROUTE_GRID },
            onOpenDrawerCategory = { route = ROUTE_DRAWER_CATEGORY },
            onOpenDrawerBlur = { route = ROUTE_DRAWER_BLUR },
            onOpenPageEffect = { route = ROUTE_PAGE_EFFECT },
            onOpenRemovalEffect = { route = ROUTE_REMOVAL_EFFECT },
            onOpenIconShape = { route = ROUTE_ICON_SHAPE },
            onOpenIconSize = { route = ROUTE_ICON_SIZE },
            onOpenFolderStyle = { route = ROUTE_FOLDER_STYLE },
            onOpenFolderOpenMode = { route = ROUTE_FOLDER_OPEN_MODE },
            onOpenFolderGlass = { route = ROUTE_FOLDER_GLASS },
            onBack = onBack,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScaffold(
    title: String,
    onBack: () -> Unit,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MxSettingsColors.page,
        topBar = {
            TopAppBar(
                title = { Text(title) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MxSettingsColors.page,
                    scrolledContainerColor = MxSettingsColors.page,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.mx_navigate_up),
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = bottomBar,
        content = content,
    )
}

@Composable
private fun MainSettings(
    activity: Activity,
    repo: MxSettingsRepository,
    resumeCount: Int,
    onOpenGrid: () -> Unit,
    onOpenDrawerCategory: () -> Unit,
    onOpenDrawerBlur: () -> Unit,
    onOpenPageEffect: () -> Unit,
    onOpenRemovalEffect: () -> Unit,
    onOpenIconShape: () -> Unit,
    onOpenIconSize: () -> Unit,
    onOpenFolderStyle: () -> Unit,
    onOpenFolderOpenMode: () -> Unit,
    onOpenFolderGlass: () -> Unit,
    onBack: () -> Unit,
) {
    // Re-read on resume: grid, notification access and search provider can change elsewhere.
    val grid = remember(resumeCount) { repo.currentGrid }
    val drawerCategoryMode = remember(resumeCount) { repo.drawerCategoryMode }
    val drawerBlurStyle = remember(resumeCount) { repo.drawerBlurStyle }
    val pageEffect = remember(resumeCount) { repo.pageEffect }
    val deleteEffect = remember(resumeCount) { repo.deleteEffect }
    val uninstallEffect = remember(resumeCount) { repo.uninstallEffect }
    var hapticFeedbackEnabled by remember(resumeCount) {
        mutableStateOf(repo.hapticFeedbackEnabled)
    }
    val iconShape = MxIconShapes.resolve(repo.iconShapeKey)
    val iconSize = remember(resumeCount) { repo.iconSizePercent }
    val folderStyle = remember(resumeCount) { repo.folderStyle }
    val folderOpenMode = remember(resumeCount) { repo.folderOpenMode }
    val folderGlass = remember(resumeCount) { repo.folderGlass }
    val dotsState = remember(resumeCount) { repo.notificationDotsState() }
    val searchProviderIntent = remember(resumeCount) { repo.searchProviderIntent() }
    val searchProviderLabel = remember(resumeCount) { repo.searchProviderLabel() }
    var homeOnlyMode by remember(resumeCount) { mutableStateOf(repo.homeOnlyMode) }
    var addNewApps by remember(resumeCount) { mutableStateOf(repo.addNewAppsToHome) }
    var showSearchBar by remember(resumeCount) { mutableStateOf(repo.showSearchBar) }
    val canCustomizeSearch = remember(resumeCount, showSearchBar) { repo.canCustomizeSearchBar() }
    var showAccessDialog by remember { mutableStateOf(false) }

    SettingsScaffold(title = stringResource(R.string.settings_button_text), onBack = onBack) {
        padding ->
        LazyColumn(
            contentPadding = padding,
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            item {
                SettingsGroup(stringResource(R.string.mx_settings_section_layout)) {
                    if (repo.isGridSupported) {
                        entry {
                            SettingsItem(
                                title = stringResource(R.string.mx_grid_title),
                                summary = stringResource(
                                    R.string.mx_grid_summary, grid.columns, grid.rows,
                                ),
                                onClick = onOpenGrid,
                            )
                        }
                    }
                    entry {
                        HomeOnlyModeCard(
                            checked = homeOnlyMode,
                            onCheckedChange = {
                                homeOnlyMode = it
                                repo.homeOnlyMode = it
                            },
                        )
                    }
                }
            }

            if (!homeOnlyMode) {
                item {
                    SettingsGroup(stringResource(R.string.mx_settings_section_drawer)) {
                        entry {
                            SettingsItem(
                                title = stringResource(R.string.mx_drawer_category_title),
                                summary = stringResource(drawerCategoryMode.labelRes),
                                onClick = onOpenDrawerCategory,
                            )
                        }
                        entry {
                            SettingsItem(
                                title = stringResource(R.string.mx_drawer_blur_title),
                                summary = stringResource(drawerBlurStyle.labelRes),
                                onClick = onOpenDrawerBlur,
                            )
                        }
                        entry {
                            SwitchItem(
                                title = stringResource(R.string.auto_add_shortcuts_label),
                                summary = stringResource(R.string.auto_add_shortcuts_description),
                                checked = addNewApps,
                                onCheckedChange = {
                                    addNewApps = it
                                    repo.addNewAppsToHome = it
                                },
                            )
                        }
                    }
                }
            }

            item {
                SettingsGroup(stringResource(R.string.mx_settings_section_icons_folders)) {
                    entry {
                        SettingsItem(
                            title = stringResource(R.string.mx_icon_shape_title),
                            summary = stringResource(iconShape.titleId),
                            onClick = onOpenIconShape,
                        )
                    }
                    entry {
                        SettingsItem(
                            title = stringResource(R.string.mx_icon_size_title),
                            summary = stringResource(R.string.mx_icon_size_value, iconSize),
                            onClick = onOpenIconSize,
                        )
                    }
                    entry {
                        SettingsItem(
                            title = stringResource(R.string.mx_folder_style_title),
                            summary = stringResource(folderStyle.label),
                            onClick = onOpenFolderStyle,
                        )
                    }
                    entry {
                        SettingsItem(
                            title = stringResource(R.string.mx_folder_open_mode_title),
                            summary = stringResource(folderOpenMode.label),
                            onClick = onOpenFolderOpenMode,
                        )
                    }
                    entry {
                        SettingsItem(
                            title = stringResource(R.string.mx_folder_glass_title),
                            summary = stringResource(folderGlass.labelRes),
                            onClick = onOpenFolderGlass,
                        )
                    }
                }
            }

            item {
                SettingsGroup(stringResource(R.string.mx_settings_section_effects)) {
                    entry {
                        SettingsItem(
                            title = stringResource(R.string.mx_page_effect_title),
                            summary = stringResource(pageEffect.label),
                            onClick = onOpenPageEffect,
                        )
                    }
                    entry {
                        SettingsItem(
                            title = stringResource(R.string.mx_removal_effect_title),
                            summary = if (deleteEffect == uninstallEffect) {
                                stringResource(deleteEffect.label)
                            } else {
                                stringResource(
                                    R.string.mx_removal_effect_summary_pair,
                                    stringResource(deleteEffect.label),
                                    stringResource(uninstallEffect.label),
                                )
                            },
                            onClick = onOpenRemovalEffect,
                        )
                    }
                }
            }

            item {
                SettingsGroup(stringResource(R.string.mx_settings_section_general)) {
                    if (repo.isNotificationDotsSupported) {
                        entry {
                            SettingsItem(
                                title = stringResource(R.string.notification_dots_title),
                                summary = stringResource(
                                    when (dotsState) {
                                        NotificationDotsState.ON ->
                                            R.string.notification_dots_desc_on
                                        NotificationDotsState.OFF ->
                                            R.string.notification_dots_desc_off
                                        NotificationDotsState.MISSING_ACCESS ->
                                            R.string.title_missing_notification_access
                                    }
                                ),
                                showWarning = dotsState == NotificationDotsState.MISSING_ACCESS,
                                onClick = {
                                    if (dotsState == NotificationDotsState.MISSING_ACCESS) {
                                        showAccessDialog = true
                                    } else {
                                        activity.startSafely(repo.notificationSettingsIntent())
                                    }
                                },
                            )
                        }
                    }
                    entry {
                        SwitchItem(
                            title = stringResource(R.string.mx_haptic_feedback_title),
                            summary = stringResource(R.string.mx_haptic_feedback_summary),
                            checked = hapticFeedbackEnabled,
                            onCheckedChange = {
                                hapticFeedbackEnabled = it
                                repo.hapticFeedbackEnabled = it
                            },
                        )
                    }
                }
            }

            if (repo.isSearchBarSectionSupported) {
                item {
                    SettingsGroup(stringResource(R.string.search_bar_settings)) {
                        if (searchProviderIntent != null) {
                            entry {
                                SettingsItem(
                                    title = stringResource(R.string.search_provider_title),
                                    summary = searchProviderLabel.toString(),
                                    onClick = { activity.startSafely(searchProviderIntent) },
                                )
                            }
                        }
                        entry {
                            SwitchItem(
                                title = stringResource(R.string.title_show_search_bar),
                                summary = stringResource(R.string.subtitle_show_search_bar),
                                checked = showSearchBar,
                                onCheckedChange = {
                                    showSearchBar = it
                                    repo.showSearchBar = it
                                },
                            )
                        }
                        if (canCustomizeSearch) {
                            entry {
                                SettingsItem(
                                    title = stringResource(R.string.search_bar_customize),
                                    onClick = { repo.customizeSearchBar(activity) },
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showAccessDialog) {
        NotificationAccessDialog(
            onConfirm = {
                showAccessDialog = false
                activity.startSafely(repo.notificationAccessIntent())
            },
            onDismiss = { showAccessDialog = false },
        )
    }
}

@Composable
private fun NotificationAccessDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.title_missing_notification_access)) },
        text = {
            Text(
                stringResource(
                    R.string.msg_missing_notification_access,
                    stringResource(R.string.derived_app_name),
                )
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.title_change_settings)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

/** Collects the rows of one [SettingsGroup] so each can get its position-dependent shape. */
internal class SettingsGroupScope {
    val entries = mutableListOf<@Composable () -> Unit>()

    fun entry(content: @Composable () -> Unit) {
        entries += content
    }
}

/**
 * A section header followed by its rows as cards. The group reads as one rounded block: the
 * outer corners are large, the corners between rows small, with a thin gap between rows.
 */
@Composable
internal fun SettingsGroup(header: String, content: SettingsGroupScope.() -> Unit) {
    val entries = SettingsGroupScope().apply(content).entries
    if (entries.isEmpty()) return
    SectionHeader(header)
    Column(verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
        entries.forEachIndexed { i, entry ->
            val top = if (i == 0) OUTER_CORNER else INNER_CORNER
            val bottom = if (i == entries.lastIndex) OUTER_CORNER else INNER_CORNER
            Surface(
                shape = RoundedCornerShape(top, top, bottom, bottom),
                color = MxSettingsColors.card,
                modifier = Modifier.fillMaxWidth(),
            ) {
                entry()
            }
        }
    }
}

@Composable
internal fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 10.dp),
    )
}

/** Row with a large title and smaller summary, vertically centered against the trailing slot. */
@Composable
private fun SettingsRow(
    title: String,
    summary: String?,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (summary == null) 64.dp else 76.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = title,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (summary != null) {
                Text(
                    text = summary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(16.dp))
            trailing()
        }
    }
}

@Composable
internal fun SettingsItem(
    title: String,
    summary: String? = null,
    showWarning: Boolean = false,
    onClick: () -> Unit,
) {
    SettingsRow(
        title = title,
        summary = summary,
        onClick = onClick,
        trailing =
            if (showWarning) {
                {
                    Icon(
                        Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            } else null,
    )
}

@Composable
internal fun SwitchItem(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    SettingsRow(
        title = title,
        summary = summary,
        onClick = { onCheckedChange(!checked) },
        trailing = { Switch(checked = checked, onCheckedChange = null) },
    )
}

private const val ROUTE_MAIN = "main"
private const val ROUTE_GRID = "grid"
private const val ROUTE_PAGE_EFFECT = "page_effect"
private const val ROUTE_REMOVAL_EFFECT = "removal_effect"
private const val ROUTE_ICON_SHAPE = "icon_shape"
private const val ROUTE_ICON_SIZE = "icon_size"
private const val ROUTE_FOLDER_STYLE = "folder_style"
private const val ROUTE_FOLDER_OPEN_MODE = "folder_open_mode"
private const val ROUTE_FOLDER_GLASS = "folder_glass"
private const val ROUTE_DRAWER_CATEGORY = "drawer_category"
private const val ROUTE_DRAWER_BLUR = "drawer_blur"

private val OUTER_CORNER = 24.dp
private val INNER_CORNER = 6.dp
private val GROUP_GAP = 2.dp

private fun Activity.startSafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // The target settings screen is optional on some builds.
    } catch (e: SecurityException) {
        // Same as above: some OEM builds restrict these screens.
    }
}
