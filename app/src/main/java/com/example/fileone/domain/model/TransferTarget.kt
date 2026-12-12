package com.example.fileone.domain.model

/** 目标目录是否落在被移动项自身或其子目录内（会造成自我嵌套）。 */
fun isMoveTargetInvalid(items: List<FileItem>, targetDir: String): Boolean =
    items.any { item ->
        item.isDirectory &&
            (targetDir == item.path || targetDir.startsWith(item.path.trimEnd('/') + "/"))
    }
