package com.swarupchanda.cleora.domain.util

/**
 * Folders and extensions the user excluded from analysis. Folders match whole leading segments
 * case-insensitively ("DCIM/Camera" excludes "DCIM/Camera/Raw/" but "DCIM/Cam" does not exclude
 * "DCIM/Camera/"); extensions match case-insensitively with or without a leading dot.
 */
class ExclusionRules(folders: Set<String>, extensions: Set<String>) {
    private val folders: Array<String> = folders
        .map { it.trim().replace('\\', '/').trim('/') }
        .filter { it.isNotEmpty() }
        .distinct()
        .toTypedArray()

    private val extensions: Array<String> = extensions
        .map { it.trim().trimStart('.').lowercase() }
        .filter { it.isNotEmpty() }
        .distinct()
        .toTypedArray()

    fun isExcluded(relativePath: String, fileName: String): Boolean =
        isFolderExcluded(relativePath) || isExtensionExcluded(fileName)

    private fun isFolderExcluded(path: String): Boolean {
        if (folders.isEmpty()) return false
        var start = 0
        var end = path.length
        while (start < end && path[start] == '/') start++
        while (end > start && path[end - 1] == '/') end--
        val length = end - start
        for (folder in folders) {
            if (folder.length > length) continue
            if (!path.regionMatches(start, folder, 0, folder.length, ignoreCase = true)) continue
            if (folder.length == length || path[start + folder.length] == '/') return true
        }
        return false
    }

    private fun isExtensionExcluded(fileName: String): Boolean {
        if (extensions.isEmpty()) return false
        val nameStart = fileName.lastIndexOf('/') + 1
        for (extension in extensions) {
            val dot = fileName.length - extension.length - 1
            // The dot must not be the first character of the name: ".nomedia" has no extension.
            if (dot <= nameStart || fileName[dot] != '.') continue
            if (fileName.regionMatches(dot + 1, extension, 0, extension.length, ignoreCase = true)) return true
        }
        return false
    }

    companion object {
        val NONE: ExclusionRules = ExclusionRules(emptySet(), emptySet())
    }
}
