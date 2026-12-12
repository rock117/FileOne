package com.example.fileone.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

data class Crumb(val label: String, val path: String)

/**
 * 由绝对路径生成面包屑。rootLabel 由 UI 层传入，数据层不依赖资源。
 */
fun buildCrumbs(path: String, rootPath: String, rootLabel: String): List<Crumb> {
    if (path.isEmpty()) return emptyList()

    if (!path.startsWith(rootPath)) {
        val parts = path.trim('/').split('/').filter { it.isNotEmpty() }
        return parts.mapIndexed { index, segment ->
            Crumb(segment, "/" + parts.take(index + 1).joinToString("/"))
        }
    }

    val crumbs = mutableListOf(Crumb(rootLabel, rootPath))
    val relative = path.removePrefix(rootPath).trim('/')
    if (relative.isNotEmpty()) {
        var current = rootPath
        for (segment in relative.split('/')) {
            current = "$current/$segment"
            crumbs += Crumb(segment, current)
        }
    }
    return crumbs
}

@Composable
fun BreadcrumbBar(
    crumbs: List<Crumb>,
    onCrumbClick: (Crumb) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        itemsIndexed(crumbs) { index, crumb ->
            Text(
                text = crumb.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (index == crumbs.lastIndex) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clickable(enabled = index != crumbs.lastIndex) { onCrumbClick(crumb) }
                    .padding(vertical = 6.dp, horizontal = 4.dp),
            )
            if (index != crumbs.lastIndex) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
        }
    }
}
