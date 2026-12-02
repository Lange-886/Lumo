package io.github.cinevault.player.data.vfs

data class RenamePreviewItem(
    val originalPath: String,
    val originalName: String,
    val newName: String,
    val changed: Boolean,
    val error: String? = null
)

data class RenamePreset(
    val label: String,
    val pattern: String,
    val replacement: String,
    val isRegex: Boolean = true
)

object BatchRenameEngine {
    val PRESETS = listOf(
        RenamePreset(
            label = "移除方括号前缀 [字幕组/站点]",
            pattern = """^(\[[^\]]+\]|【[^】]+】)\s*""",
            replacement = "",
            isRegex = true
        ),
        RenamePreset(
            label = "EP01 → S01E01",
            pattern = """(?i)\bEP(\d{1,3})\b""",
            replacement = "S01E$1",
            isRegex = true
        ),
        RenamePreset(
            label = "第01集 → S01E01",
            pattern = """第(\d{1,3})[集话話]""",
            replacement = "S01E$1",
            isRegex = true
        ),
        RenamePreset(
            label = "下划线转空格",
            pattern = "_",
            replacement = " ",
            isRegex = false
        )
    )

    fun preview(
        files: List<VfsFile>,
        pattern: String,
        replacement: String,
        isRegex: Boolean = true,
        preserveExtension: Boolean = true
    ): List<RenamePreviewItem> {
        if (pattern.isEmpty()) {
            return files.map {
                RenamePreviewItem(it.path, it.name, it.name, changed = false)
            }
        }
        val compiled = if (isRegex) {
            runCatching { Regex(pattern) }.getOrElse { ex ->
                return files.map {
                    RenamePreviewItem(it.path, it.name, it.name, changed = false, error = "正则语法错误: ${ex.message}")
                }
            }
        } else null

        val plannedNames = mutableSetOf<String>()
        return files.map { file ->
            val dotIdx = if (preserveExtension && !file.isDirectory) file.name.lastIndexOf('.') else -1
            val stem = if (dotIdx > 0) file.name.substring(0, dotIdx) else file.name
            val ext = if (dotIdx > 0) file.name.substring(dotIdx) else ""

            val newStem = if (compiled != null) {
                runCatching { compiled.replace(stem, replacement) }.getOrDefault(stem)
            } else {
                stem.replace(pattern, replacement)
            }.trim()

            val candidate = "$newStem$ext"
            val error = when {
                newStem.isBlank() -> "文件名不能为空"
                candidate.contains('/') || candidate.contains('\\') -> "文件名不能包含路径分隔符"
                !plannedNames.add(candidate.lowercase()) -> "重命名冲突: 与其他文件重名"
                else -> null
            }
            RenamePreviewItem(
                originalPath = file.path,
                originalName = file.name,
                newName = candidate,
                changed = error == null && candidate != file.name,
                error = error
            )
        }
    }
}
