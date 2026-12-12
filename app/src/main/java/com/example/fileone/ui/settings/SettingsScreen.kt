package com.example.fileone.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fileone.R
import com.example.fileone.data.settings.AccentColor
import com.example.fileone.data.settings.ThemeMode
import com.example.fileone.domain.model.SortField
import com.example.fileone.domain.model.ViewMode
import com.example.fileone.ui.common.formatBytes
import com.example.fileone.ui.storage.rememberSafTreeLauncher

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var confirmEmptyTrash by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.preview_back),
                        )
                    }
                },
                title = { Text(stringResource(R.string.settings_title)) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp),
        ) {
            item { SectionHeader(stringResource(R.string.settings_appearance)) }
            item {
                ThemeModeRow(
                    current = settings.themeMode,
                    onChange = viewModel::setThemeMode,
                )
            }
            if (state.supportsDynamicColor) {
                item {
                    SwitchRow(
                        title = stringResource(R.string.settings_dynamic_color),
                        subtitle = stringResource(R.string.settings_dynamic_color_hint),
                        checked = settings.dynamicColor,
                        onCheckedChange = viewModel::setDynamicColor,
                    )
                }
            }
            item {
                AccentRow(
                    current = settings.accent,
                    enabled = !settings.dynamicColor || !state.supportsDynamicColor,
                    onChange = viewModel::setAccent,
                )
            }

            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item { SectionHeader(stringResource(R.string.settings_browsing)) }
            item {
                SwitchRow(
                    title = stringResource(R.string.browser_hidden_show),
                    subtitle = stringResource(R.string.settings_show_hidden_hint),
                    checked = settings.showHidden,
                    onCheckedChange = viewModel::setShowHidden,
                )
            }
            item {
                SortRow(current = settings.defaultSort.field, onChange = viewModel::setDefaultSort)
            }
            item {
                ViewRow(current = settings.defaultViewMode, onChange = viewModel::setDefaultViewMode)
            }
            item {
                ActionRow(
                    title = stringResource(R.string.settings_reset_dir_prefs),
                    subtitle = stringResource(R.string.settings_reset_dir_prefs_hint),
                    onClick = viewModel::resetDirectoryPreferences,
                )
            }

            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item { SectionHeader(stringResource(R.string.settings_trash)) }
            item {
                RetentionRow(
                    days = settings.trashRetentionDays,
                    onChange = viewModel::setRetentionDays,
                )
            }
            item {
                ActionRow(
                    title = stringResource(R.string.settings_empty_trash),
                    subtitle = stringResource(
                        R.string.settings_trash_usage,
                        state.trashCount,
                        formatBytes(state.trashBytes),
                    ),
                    onClick = { confirmEmptyTrash = true },
                )
            }

            if (state.openWith.isNotEmpty()) {
                item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
                item { SectionHeader(stringResource(R.string.settings_open_with)) }
                items(state.openWith) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.forgetOpenWith(entry.mimeType) }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = entry.mimeType,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = entry.className,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_remove),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                item {
                    TextButton(
                        onClick = viewModel::clearOpenWith,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    ) {
                        Text(stringResource(R.string.settings_clear_all))
                    }
                }
            }

            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item { SectionHeader(stringResource(R.string.settings_permissions)) }
            item {
                ActionRow(
                    title = stringResource(R.string.settings_permission_status),
                    subtitle = when {
                        state.accessLevel == com.example.fileone.data.storage.AccessLevel.FULL ->
                            stringResource(R.string.storage_level_full)

                        state.accessLevel == com.example.fileone.data.storage.AccessLevel.MEDIA ->
                            stringResource(R.string.storage_level_media)

                        else -> stringResource(R.string.storage_level_none)
                    },
                    onClick = {
                        if (state.supportsAllFiles) {
                            context.startActivity(viewModel.allFilesIntent())
                        }
                    },
                )
            }
            item {
                val grantSaf = rememberSafTreeLauncher { uri -> viewModel.grantAndroidData(uri) }
                ActionRow(
                    title = stringResource(R.string.settings_android_data),
                    subtitle = stringResource(R.string.settings_android_data_hint),
                    onClick = grantSaf,
                )
            }
        }
    }

    if (confirmEmptyTrash) {
        AlertDialog(
            onDismissRequest = { confirmEmptyTrash = false },
            title = { Text(stringResource(R.string.settings_empty_trash)) },
            text = { Text(stringResource(R.string.settings_empty_trash_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmEmptyTrash = false
                        viewModel.emptyTrash()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.op_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmptyTrash = false }) {
                    Text(stringResource(R.string.op_cancel))
                }
            },
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ThemeModeRow(current: ThemeMode, onChange: (ThemeMode) -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp)) {
        ThemeMode.entries.forEach { mode ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onChange(mode) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = current == mode, onClick = { onChange(mode) })
                Text(text = mode.label(), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun AccentRow(current: AccentColor, enabled: Boolean, onChange: (AccentColor) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(
            text = stringResource(R.string.settings_accent),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AccentColor.entries.forEach { accent ->
                FilterChip(
                    selected = current == accent,
                    onClick = { if (enabled) onChange(accent) },
                    enabled = enabled,
                    label = { Text(accent.label()) },
                )
            }
        }
    }
}

@Composable
private fun SortRow(current: SortField, onChange: (SortField) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(
            text = stringResource(R.string.settings_default_sort),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SortField.entries.forEach { field ->
                FilterChip(
                    selected = current == field,
                    onClick = { onChange(field) },
                    label = { Text(field.label()) },
                )
            }
        }
    }
}

@Composable
private fun ViewRow(current: ViewMode, onChange: (ViewMode) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(
            text = stringResource(R.string.settings_default_view),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = current == ViewMode.LIST,
                onClick = { onChange(ViewMode.LIST) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            ) {
                Text(stringResource(R.string.browser_view_list))
            }
            SegmentedButton(
                selected = current == ViewMode.GRID,
                onClick = { onChange(ViewMode.GRID) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            ) {
                Text(stringResource(R.string.browser_view_grid))
            }
        }
    }
}

@Composable
private fun RetentionRow(days: Int, onChange: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(
            text = stringResource(R.string.settings_retention),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7, 30, 90, 0).forEach { option ->
                FilterChip(
                    selected = days == option,
                    onClick = { onChange(option) },
                    label = {
                        Text(if (option == 0) stringResource(R.string.settings_retention_never) else "$option 天")
                    },
                )
            }
        }
    }
}

@Composable
private fun ThemeMode.label(): String = stringResource(
    when (this) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
        ThemeMode.BLACK -> R.string.theme_black
    },
)

@Composable
private fun AccentColor.label(): String = stringResource(
    when (this) {
        AccentColor.VIOLET -> R.string.accent_violet
        AccentColor.BLUE -> R.string.accent_blue
        AccentColor.GREEN -> R.string.accent_green
        AccentColor.ORANGE -> R.string.accent_orange
        AccentColor.PINK -> R.string.accent_pink
    },
)

@Composable
private fun SortField.label(): String = stringResource(
    when (this) {
        SortField.NAME -> R.string.browser_sort_name
        SortField.SIZE -> R.string.browser_sort_size
        SortField.MODIFIED -> R.string.browser_sort_modified
        SortField.TYPE -> R.string.browser_sort_type
    },
)
