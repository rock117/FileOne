package com.example.fileone.domain.model

import net.sourceforge.pinyin4j.PinyinHelper

/**
 * 汉字转全拼与首字母，用于中文文件名搜索（"工作" / "gongzuo" / "gz" 都能命中）。
 * 结果按文件名缓存，避免滚动或重复搜索时反复转换。
 */
object PinyinIndex {

    data class Forms(val full: String, val initials: String)

    private val cache = object : LinkedHashMap<String, Forms>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Forms>): Boolean =
            size > CACHE_SIZE
    }

    fun forms(text: String): Forms = synchronized(cache) {
        cache[text] ?: build(text).also { cache[text] = it }
    }

    private fun build(text: String): Forms {
        val full = StringBuilder(text.length * 2)
        val initials = StringBuilder(text.length)
        for (ch in text) {
            val pinyin = runCatching { PinyinHelper.toHanyuPinyinStringArray(ch) }.getOrNull()
            val first = pinyin?.firstOrNull()?.filter { it.isLetter() }?.lowercase()
            if (!first.isNullOrEmpty()) {
                full.append(first)
                initials.append(first.first())
            } else {
                val lower = ch.lowercaseChar()
                full.append(lower)
                if (lower.isLetterOrDigit()) initials.append(lower)
            }
        }
        return Forms(full.toString(), initials.toString())
    }

    private const val CACHE_SIZE = 512
}
