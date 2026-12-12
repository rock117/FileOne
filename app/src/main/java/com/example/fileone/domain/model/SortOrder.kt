package com.example.fileone.domain.model

enum class SortField { NAME, SIZE, MODIFIED, TYPE }

enum class SortDirection { ASC, DESC }

enum class ViewMode { LIST, GRID }

data class SortOrder(
    val field: SortField = SortField.NAME,
    val direction: SortDirection = SortDirection.ASC,
) {
    /** 目录始终排在文件前面，再按选定字段排序。 */
    fun apply(items: List<FileItem>): List<FileItem> {
        val fieldComparator: Comparator<FileItem> = when (field) {
            SortField.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            SortField.SIZE -> compareBy { it.size }
            SortField.MODIFIED -> compareBy { it.lastModified }
            SortField.TYPE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.extension }
        }
        val directed = if (direction == SortDirection.ASC) fieldComparator else fieldComparator.reversed()
        return items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.then(directed))
    }

    fun toggle(field: SortField): SortOrder =
        if (this.field == field) {
            copy(direction = if (direction == SortDirection.ASC) SortDirection.DESC else SortDirection.ASC)
        } else {
            SortOrder(field, SortDirection.ASC)
        }
}
