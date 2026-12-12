package com.example.fileone.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.fileone.domain.model.FileItem

private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#"

/** 首字母索引条：点击跳到该字母开头的第一个条目。 */
@Composable
fun AlphabetIndexBar(
    items: List<FileItem>,
    onLetterClick: (Char) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(24.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        for (letter in ALPHABET) {
            val enabled = indexOfLetter(items, letter) >= 0
            Text(
                text = letter.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = if (enabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                },
                modifier = Modifier
                    .clickable(enabled = enabled) { onLetterClick(letter) }
                    .padding(vertical = 1.dp),
            )
        }
    }
}

/** 返回该字母对应条目的下标；'#' 代表非字母开头。 */
fun indexOfLetter(items: List<FileItem>, letter: Char): Int {
    if (letter == '#') {
        return items.indexOfFirst { item ->
            val first = item.name.firstOrNull()?.uppercaseChar()
            first == null || first !in 'A'..'Z'
        }
    }
    return items.indexOfFirst { it.name.firstOrNull()?.uppercaseChar() == letter }
}
