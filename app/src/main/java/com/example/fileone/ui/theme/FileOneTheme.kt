package com.example.fileone.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * 主题入口占位：设计令牌与四模式主题体系在任务 12.1 中填充，
 * 所有界面统一从这里取主题，避免页面各自包裹 MaterialTheme。
 */
@Composable
fun FileOneTheme(content: @Composable () -> Unit) {
    MaterialTheme(content = content)
}
