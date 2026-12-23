package com.android.launcher3.mx.settings

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.launcher3.R
import com.android.launcher3.mx.glass.MxDrawerBlurStyle

@Composable
internal fun MxDrawerBlurScreen(repo: MxSettingsRepository, onBack: () -> Unit) {
    var selected by remember(repo) { mutableStateOf(repo.drawerBlurStyle) }
    DrawerBlurPicker(
        selected = selected,
        onSelected = { style ->
            if (style != selected) {
                repo.drawerBlurStyle = style
                selected = style
            }
        },
        onBack = onBack,
    )
}

@Composable
private fun DrawerBlurPicker(
    selected: MxDrawerBlurStyle,
    onSelected: (MxDrawerBlurStyle) -> Unit,
    onBack: () -> Unit,
) {
    SettingsScaffold(title = stringResource(R.string.mx_drawer_blur_title), onBack = onBack) {
        padding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .selectableGroup()
                    .padding(top = 8.dp, bottom = 24.dp),
            ) {
                for (style in MxDrawerBlurStyle.entries) {
                    val isSelected = style == selected
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 76.dp)
                            .background(
                                if (isSelected) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MxSettingsColors.page
                                },
                            )
                            .selectable(selected = isSelected, role = Role.RadioButton) {
                                onSelected(style)
                            }
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = stringResource(style.labelRes),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = stringResource(style.summaryRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        RadioButton(selected = isSelected, onClick = null)
                    }
                }
            }
        }
    }
}

@Preview(name = "Drawer blur", widthDp = 393, heightDp = 640)
@Preview(
    name = "Drawer blur (dark)",
    widthDp = 393,
    heightDp = 640,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DrawerBlurPickerPreview() {
    MxSettingsTheme {
        DrawerBlurPicker(
            selected = MxDrawerBlurStyle.FROSTED,
            onSelected = {},
            onBack = {},
        )
    }
}
