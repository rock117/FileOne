package com.example.fileone.ui.common

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val UNIT = 1024.0

/** 与系统文件管理器一致的紧凑体积格式：1.2 MB / 856 KB。 */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= UNIT && index < units.lastIndex) {
        value /= UNIT
        index++
    }
    return if (index == 0) {
        "${bytes} ${units[index]}"
    } else {
        String.format(Locale.getDefault(), "%.1f %s", value, units[index])
    }
}

/** 列表里显示的紧凑时间：今年内只显示月日时分，跨年显示年月日。 */
fun formatModifiedTime(millis: Long): String {
    if (millis <= 0L) return ""
    val date = Date(millis)
    val now = Date()
    val sameYear = SimpleDateFormat("yyyy", Locale.getDefault()).format(date) ==
        SimpleDateFormat("yyyy", Locale.getDefault()).format(now)
    val pattern = if (sameYear) "MM-dd HH:mm" else "yyyy-MM-dd"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(date)
}
