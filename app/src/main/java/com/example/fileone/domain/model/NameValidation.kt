package com.example.fileone.domain.model

enum class NameError { EMPTY, INVALID_CHAR, DUPLICATE }

/** 新建/重命名共用的名称校验：空、非法字符、与同级重名。 */
fun validateName(rawName: String, siblingNames: Collection<String>): NameError? {
    val name = rawName.trim()
    return when {
        name.isEmpty() -> NameError.EMPTY
        name == "." || name == ".." -> NameError.INVALID_CHAR
        name.any { it == '/' || it == '\\' || it == '\u0000' } -> NameError.INVALID_CHAR
        siblingNames.any { it.equals(name, ignoreCase = true) } -> NameError.DUPLICATE
        else -> null
    }
}

/** 批量重命名预览中是否存在重名（含大小写差异）。 */
fun hasDuplicateNames(names: List<String>): Boolean =
    names.map { it.lowercase() }.toSet().size != names.size
