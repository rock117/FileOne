package com.example.fileone.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.fileone.R
import com.example.fileone.domain.model.FileItem

/** 快捷面板可展示的动作，调用方按上下文裁剪，避免出现点了没反应的入口。 */
enum class SheetAction {
    OPEN, REVEAL, SHARE, RENAME, COPY, CUT, MOVE_TO, PROPERTIES, DELETE, BATCH_RENAME, FAVORITE, PACK_SHARE,
}

/**
 * 长按后的快捷操作面板：单项给完整动作，多选给批量动作。
 * 语义与底部操作栏一致，避免两套入口行为不同。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickActionSheet(
    items: List<FileItem>,
    onDismiss: () -> Unit,
    onOpen: (FileItem) -> Unit,
    onShare: (List<FileItem>) -> Unit,
    onRename: (FileItem) -> Unit,
    onCopy: (List<FileItem>) -> Unit,
    onCut: (List<FileItem>) -> Unit,
    onMoveTo: (List<FileItem>) -> Unit,
    onDelete: (List<FileItem>) -> Unit,
    onProperties: (FileItem) -> Unit,
    onBatchRename: (List<FileItem>) -> Unit,
    onRevealInFolder: ((FileItem) -> Unit)? = null,
    onFavorite: ((FileItem) -> Unit)? = null,
    onPackShare: ((List<FileItem>) -> Unit)? = null,
    actions: Set<SheetAction> = SheetAction.entries.toSet(),
) {
    if (items.isEmpty()) return
    val single = items.singleOrNull()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                text = single?.name ?: stringResource(R.string.browser_selected_count, items.size),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )

            if (single != null) {
                if (SheetAction.OPEN in actions) {
                    ActionRow(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.op_open)) {
                        onDismiss(); onOpen(single)
                    }
                }
                if (SheetAction.REVEAL in actions && onRevealInFolder != null) {
                    ActionRow(Icons.Outlined.FolderOpen, stringResource(R.string.op_reveal)) {
                        onRevealInFolder(single)
                    }
                }
                if (SheetAction.SHARE in actions) {
                    ActionRow(Icons.Outlined.Share, stringResource(R.string.op_share)) {
                        onDismiss(); onShare(items)
                    }
                }
                if (SheetAction.FAVORITE in actions && onFavorite != null && single.isDirectory) {
                    ActionRow(Icons.Outlined.StarBorder, stringResource(R.string.favorites_add)) {
                        onDismiss(); onFavorite(single)
                    }
                }
                if (SheetAction.RENAME in actions) {
                    ActionRow(Icons.Outlined.DriveFileRenameOutline, stringResource(R.string.op_rename)) {
                        onDismiss(); onRename(single)
                    }
                }
                if (SheetAction.COPY in actions) {
                    ActionRow(Icons.Outlined.ContentCopy, stringResource(R.string.op_copy)) {
                        onDismiss(); onCopy(items)
                    }
                }
                if (SheetAction.CUT in actions) {
                    ActionRow(Icons.AutoMirrored.Outlined.DriveFileMove, stringResource(R.string.op_cut)) {
                        onDismiss(); onCut(items)
                    }
                }
                if (SheetAction.MOVE_TO in actions) {
                    ActionRow(Icons.AutoMirrored.Outlined.DriveFileMove, stringResource(R.string.op_move_to)) {
                        onDismiss(); onMoveTo(items)
                    }
                }
                if (SheetAction.PROPERTIES in actions) {
                    ActionRow(Icons.Outlined.Info, stringResource(R.string.op_properties)) {
                        onDismiss(); onProperties(single)
                    }
                }
                if (SheetAction.DELETE in actions) {
                    ActionRow(Icons.Outlined.Delete, stringResource(R.string.op_delete), destructive = true) {
                        onDismiss(); onDelete(items)
                    }
                }
            } else {
                if (SheetAction.SHARE in actions) {
                    ActionRow(Icons.Outlined.Share, stringResource(R.string.op_share)) {
                        onDismiss(); onShare(items)
                    }
                }
                if (SheetAction.COPY in actions) {
                    ActionRow(Icons.Outlined.ContentCopy, stringResource(R.string.op_copy)) {
                        onDismiss(); onCopy(items)
                    }
                }
                if (SheetAction.CUT in actions) {
                    ActionRow(Icons.AutoMirrored.Outlined.DriveFileMove, stringResource(R.string.op_cut)) {
                        onDismiss(); onCut(items)
                    }
                }
                if (SheetAction.PACK_SHARE in actions && onPackShare != null) {
                    ActionRow(Icons.Outlined.FolderZip, stringResource(R.string.op_pack_share)) {
                        onDismiss(); onPackShare(items)
                    }
                }
                if (SheetAction.BATCH_RENAME in actions) {
                    ActionRow(Icons.Outlined.DriveFileRenameOutline, stringResource(R.string.op_batch_rename)) {
                        onDismiss(); onBatchRename(items)
                    }
                }
                if (SheetAction.DELETE in actions) {
                    ActionRow(Icons.Outlined.Delete, stringResource(R.string.op_delete), destructive = true) {
                        onDismiss(); onDelete(items)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    label: String,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = if (destructive) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (destructive) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurface,
        )
    }
}
