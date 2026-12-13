package com.example.fileone.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.fileone.R
import com.example.fileone.domain.model.FileCategory
import com.example.fileone.domain.model.FileItem
import com.example.fileone.ui.browser.FileListRow
import com.example.fileone.ui.common.formatBytes
import com.example.fileone.ui.common.formatModifiedTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onOpenCategory: (String) -> Unit,
    onOpenDirectory: (String) -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenAnalysis: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenReceived: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.dashboard_title)) },
                actions = {
                    IconButton(onClick = { viewModel.refresh(pull = true) }) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.browser_refresh),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                StorageCard(
                    used = state.summary.usedBytes,
                    total = state.summary.totalBytes,
                    onAnalyze = onOpenAnalysis,
                )
            }

            item {
                SectionRow(
                    title = stringResource(R.string.favorites_title),
                    action = stringResource(R.string.dashboard_more),
                    onAction = onOpenFavorites,
                )
            }
            item {
                if (state.favorites.isEmpty()) {
                    Text(
                        text = stringResource(R.string.favorites_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.favorites, key = { it.path }) { favorite ->
                            Card(
                                modifier = Modifier
                                    .clickable(enabled = favorite.exists) {
                                        onOpenDirectory(favorite.path)
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Star,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.size(6.dp))
                                    Text(
                                        text = favorite.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionRow(
                    title = stringResource(R.string.dashboard_categories),
                    action = stringResource(R.string.dashboard_all_files),
                    onAction = onOpenBrowser,
                )
            }
            item {
                CategoryGrid(
                    counts = state.categoryCounts,
                    accessLevel = state.accessLevel,
                    onOpen = onOpenCategory,
                )
            }

            item {
                SectionRow(
                    title = stringResource(R.string.received_title),
                    action = stringResource(R.string.received_more),
                    onAction = onOpenReceived,
                )
            }

            item {
                SectionRow(
                    title = stringResource(R.string.dashboard_recent),
                    action = stringResource(R.string.dashboard_more),
                    onAction = { onOpenCategory(CATEGORY_RECENT) },
                )
            }
            if (state.recent.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.dashboard_recent_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(state.recent.take(8), key = { it.path }) { file ->
                    FileListRow(
                        item = file,
                        selected = false,
                        thumbnailsEnabled = true,
                        onClick = { onOpenCategory(CATEGORY_RECENT) },
                        onLongClick = { onOpenCategory(CATEGORY_RECENT) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionRow(title: String, action: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun StorageCard(used: Long, total: Long, onAnalyze: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.analysis_device_usage),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${formatBytes(used)} / ${formatBytes(total)}",
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (total > 0) used.toFloat() / total else 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onAnalyze, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.analysis_title))
            }
        }
    }
}

@Composable
private fun CategoryGrid(
    counts: Map<FileCategory, Int>,
    accessLevel: com.example.fileone.data.storage.AccessLevel,
    onOpen: (String) -> Unit,
) {
    val entries = listOf(
        FileCategory.IMAGE to (Icons.Outlined.Image to R.string.category_image),
        FileCategory.VIDEO to (Icons.Outlined.Movie to R.string.category_video),
        FileCategory.AUDIO to (Icons.Outlined.AudioFile to R.string.category_audio),
        FileCategory.DOCUMENT to (Icons.Outlined.Description to R.string.category_document),
        FileCategory.APK to (Icons.Outlined.Android to R.string.category_apk),
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (category, meta) ->
                    val (icon, labelRes) = meta
                    CategoryTile(
                        icon = icon,
                        label = stringResource(labelRes),
                        count = counts[category],
                        needsPermission = accessLevel != com.example.fileone.data.storage.AccessLevel.FULL &&
                            category in setOf(FileCategory.DOCUMENT, FileCategory.APK),
                        onClick = { onOpen(category.name.lowercase()) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size < 3) {
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun CategoryTile(
    icon: ImageVector,
    label: String,
    count: Int?,
    needsPermission: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.clickable(onClick = onClick)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (needsPermission) MaterialTheme.colorScheme.outline
                else MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = when {
                    needsPermission -> stringResource(R.string.dashboard_needs_permission)
                    count == null -> ""
                    else -> "$count"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal const val CATEGORY_RECENT = "recent"

internal fun formatRecentTime(item: FileItem): String = formatModifiedTime(item.lastModified)
