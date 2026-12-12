package com.example.fileone.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.fileone.R
import com.example.fileone.data.ops.ConflictPolicy
import com.example.fileone.domain.model.FileItem
import com.example.fileone.domain.model.NameError
import com.example.fileone.domain.model.hasDuplicateNames
import com.example.fileone.domain.model.isMoveTargetInvalid
import com.example.fileone.domain.model.validateName
import com.example.fileone.ui.common.formatBytes
import com.example.fileone.ui.common.formatModifiedTime

@Composable
fun BrowserDialogs(
    dialog: BrowserDialog?,
    rootPath: String,
    onDismiss: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: (List<FileItem>, Boolean) -> Unit,
    onConflict: (ConflictPolicy) -> Unit,
    onMoveToPick: (List<FileItem>, TransferMode, String) -> Unit,
    onBatchRename: (List<Pair<FileItem, String>>) -> Unit,
    listDirectories: suspend (String) -> List<FileItem>,
) {
    when (dialog) {
        null -> Unit

        is BrowserDialog.NewFolder -> NameInputDialog(
            title = stringResource(R.string.dialog_new_folder_title),
            initialValue = "",
            existing = dialog.existing,
            confirmLabel = stringResource(R.string.op_confirm),
            onConfirm = onCreateFolder,
            onDismiss = onDismiss,
        )

        is BrowserDialog.Rename -> NameInputDialog(
            title = stringResource(R.string.dialog_rename_title),
            initialValue = dialog.item.name,
            existing = dialog.existing - dialog.item.name,
            confirmLabel = stringResource(R.string.op_confirm),
            onConfirm = onRename,
            onDismiss = onDismiss,
        )

        is BrowserDialog.DeleteConfirm -> DeleteConfirmDialog(
            items = dialog.items,
            onDeleteToTrash = { onDelete(dialog.items, false) },
            onDeletePermanent = { onDelete(dialog.items, true) },
            onDismiss = onDismiss,
        )

        is BrowserDialog.Conflict -> ConflictDialog(
            items = dialog.items,
            onPolicy = onConflict,
            onDismiss = onDismiss,
        )

        is BrowserDialog.Properties -> PropertiesDialog(dialog = dialog, onDismiss = onDismiss)

        is BrowserDialog.MoveToPicker -> MoveToPickerDialog(
            items = dialog.items,
            mode = dialog.mode,
            rootPath = rootPath,
            listDirectories = listDirectories,
            onPick = { target -> onMoveToPick(dialog.items, dialog.mode, target) },
            onDismiss = onDismiss,
        )

        is BrowserDialog.BatchRename -> BatchRenameDialog(
            items = dialog.items,
            onConfirm = onBatchRename,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun NameInputDialog(
    title: String,
    initialValue: String,
    existing: Set<String>,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(initialValue) }
    val error = validateName(value, existing)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    isError = error != null && value.isNotEmpty(),
                    label = { Text(stringResource(R.string.dialog_name_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(
                            when (error) {
                                NameError.EMPTY -> R.string.dialog_error_empty
                                NameError.INVALID_CHAR -> R.string.dialog_error_invalid
                                NameError.DUPLICATE -> R.string.dialog_error_duplicate
                            },
                        ),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value.trim()) },
                enabled = error == null,
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.op_cancel)) }
        },
    )
}

@Composable
internal fun DeleteConfirmDialog(
    items: List<FileItem>,
    onDeleteToTrash: () -> Unit,
    onDeletePermanent: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_delete_title)) },
        text = {
            Column {
                Text(stringResource(R.string.dialog_delete_message, items.size))
                Spacer(Modifier.height(8.dp))
                Text(
                    text = items.take(5).joinToString("、") { it.name } +
                        if (items.size > 5) "…" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDeleteToTrash) {
                Text(stringResource(R.string.dialog_delete_to_trash))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDeletePermanent) {
                    Text(
                        text = stringResource(R.string.dialog_delete_permanent),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.op_cancel)) }
            }
        },
    )
}

@Composable
private fun ConflictDialog(
    items: List<FileItem>,
    onPolicy: (ConflictPolicy) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_conflict_title)) },
        text = {
            Text(
                text = items.take(3).joinToString("、") { it.name } +
                    if (items.size > 3) "…" else "",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(onClick = { onPolicy(ConflictPolicy.KEEP_BOTH) }) {
                Text(stringResource(R.string.dialog_conflict_keep_both))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onPolicy(ConflictPolicy.OVERWRITE) }) {
                    Text(stringResource(R.string.dialog_conflict_overwrite))
                }
                TextButton(onClick = { onPolicy(ConflictPolicy.SKIP) }) {
                    Text(stringResource(R.string.dialog_conflict_skip))
                }
            }
        },
    )
}

@Composable
private fun PropertiesDialog(dialog: BrowserDialog.Properties, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_properties_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PropertyRow(R.string.properties_name, dialog.item.name)
                PropertyRow(R.string.properties_path, dialog.item.path)
                PropertyRow(
                    R.string.properties_size,
                    if (dialog.loading) {
                        stringResource(R.string.properties_loading)
                    } else {
                        formatBytes(dialog.size)
                    },
                )
                if (dialog.item.isDirectory) {
                    PropertyRow(R.string.properties_children, "${dialog.childCount} 项")
                }
                PropertyRow(R.string.properties_modified, formatModifiedTime(dialog.item.lastModified))
                PropertyRow(
                    R.string.properties_mime,
                    dialog.item.mimeType ?: if (dialog.item.isDirectory) "目录" else "未知",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.op_close)) }
        },
    )
}

@Composable
private fun PropertyRow(labelRes: Int, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MoveToPickerDialog(
    items: List<FileItem>,
    mode: TransferMode,
    rootPath: String,
    listDirectories: suspend (String) -> List<FileItem>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var current by remember { mutableStateOf(rootPath) }
    var directories by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(current) {
        loading = true
        directories = runCatching { listDirectories(current) }.getOrDefault(emptyList())
        loading = false
    }

    val invalidTarget = isMoveTargetInvalid(items, current)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_move_to_title)) },
        text = {
            Column {
                Text(
                    text = current,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.height(24.dp))
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        if (current != rootPath) {
                            item(key = "__up__") {
                                Text(
                                    text = "..",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            current = current.substringBeforeLast('/', rootPath)
                                                .ifEmpty { rootPath }
                                        }
                                        .padding(vertical = 10.dp),
                                )
                            }
                        }
                        items(directories, key = { it.path }) { dir ->
                            Text(
                                text = dir.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { current = dir.path }
                                    .padding(vertical = 10.dp),
                            )
                        }
                    }
                }
                if (invalidTarget) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "不能移动到自身或其子目录",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(current) }, enabled = !invalidTarget && !loading) {
                Text(stringResource(R.string.op_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.op_cancel)) }
        },
    )
}

@Composable
private fun BatchRenameDialog(
    items: List<FileItem>,
    onConfirm: (List<Pair<FileItem, String>>) -> Unit,
    onDismiss: () -> Unit,
) {
    var template by remember { mutableStateOf("{name}_{n}") }
    val preview = remember(template, items) { buildBatchRenamePreview(items, template) }
    val hasDuplicate = hasDuplicateNames(preview.map { it.second })

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_batch_rename_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = template,
                    onValueChange = { template = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.batch_rename_template_hint)) },
                    supportingText = { Text(stringResource(R.string.batch_rename_hint_help)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.batch_rename_preview),
                    style = MaterialTheme.typography.labelMedium,
                )
                LazyColumn(modifier = Modifier.heightIn(max = 200.dp)) {
                    items(preview.size) { index ->
                        val (_, name) = preview[index]
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (hasDuplicate) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (hasDuplicate) {
                    Text(
                        text = stringResource(R.string.batch_rename_conflict),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(preview) },
                enabled = !hasDuplicate && template.isNotBlank(),
            ) {
                Text(stringResource(R.string.op_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.op_cancel)) }
        },
    )
}

/** 模板变量：{n} 为序号（从 1 开始），{name} 为原名称（不含扩展名）。 */
internal fun buildBatchRenamePreview(
    items: List<FileItem>,
    template: String,
): List<Pair<FileItem, String>> = items.mapIndexed { index, item ->
    val base = item.name.substringBeforeLast('.', item.name)
    val ext = item.name.substringAfterLast('.', "")
    val renamed = template
        .replace("{n}", (index + 1).toString())
        .replace("{name}", base)
    item to if (ext.isEmpty()) renamed else "$renamed.$ext"
}
