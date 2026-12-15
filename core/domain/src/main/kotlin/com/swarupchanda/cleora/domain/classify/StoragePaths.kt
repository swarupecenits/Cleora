package com.swarupchanda.cleora.domain.classify

/** Helpers for shared-storage paths in their relative, absolute and SAF document id forms. */
object StoragePaths {
    private const val EMULATED = "/storage/emulated"
    private const val SELF_PRIMARY = "/storage/self/primary"
    private const val STORAGE = "/storage"
    private val SIMPLE_ROOTS = arrayOf("/sdcard", "/mnt/sdcard")

    /**
     * Path relative to the root of its storage volume, for example "DCIM/Camera/x.jpg" for
     * "/storage/emulated/0/DCIM/Camera/x.jpg", or null when the path is not on a known volume.
     */
    fun relativeFromAbsolute(absolutePath: String): String? {
        val path = absolutePath.trim().replace('\\', '/')
        val rest = stripVolume(path) ?: return null
        return rest.trimStart('/')
    }

    /** True when the first segment of [path] is the Download (or Downloads) folder. */
    fun isInDownloads(path: String): Boolean {
        val relative = normalize(path)
        val slash = relative.indexOf('/')
        return isDownloadSegment(if (slash < 0) relative else relative.substring(0, slash))
    }

    /**
     * Human readable parent folder: "Download/Telegram" for "Download/Telegram/x.pdf". A path ending
     * with '/' already is a folder and is returned without the slashes. Root-level files give "".
     */
    fun parentLabel(relativePath: String): String {
        val path = normalize(relativePath)
        if (path.endsWith('/')) return path.trim('/')
        val slash = path.lastIndexOf('/')
        return if (slash < 0) "" else path.substring(0, slash).trim('/')
    }

    internal fun isDownloadSegment(segment: String): Boolean =
        segment.equals("Download", ignoreCase = true) || segment.equals("Downloads", ignoreCase = true)

    /**
     * Converts relative paths, absolute paths and SAF document ids ("primary:Download/x.pdf") to a path
     * relative to the volume root. Absolute paths on unknown roots keep their segments.
     */
    internal fun normalize(path: String): String {
        var p = path.trim().replace('\\', '/')
        val colon = p.indexOf(':')
        if (colon > 0 && isDocumentVolume(p, colon)) p = p.substring(colon + 1)
        if (p.startsWith('/')) return relativeFromAbsolute(p) ?: p.trimStart('/')
        return p
    }

    // SAF document ids look like "primary:...", "1234-ABCD:..." or "raw:/storage/...".
    private fun isDocumentVolume(path: String, colon: Int): Boolean {
        for (i in 0 until colon) {
            val c = path[i]
            if (!(c.isLetterOrDigit() || c == '-' || c == '_')) return false
        }
        return true
    }

    private fun stripVolume(path: String): String? {
        stripRoot(path, SELF_PRIMARY)?.let { return it }
        if (path.startsWith("$EMULATED/", ignoreCase = true)) {
            val start = EMULATED.length + 1
            val end = path.indexOf('/', start).let { if (it < 0) path.length else it }
            if (end == start || (start until end).any { !path[it].isDigit() }) return null
            return path.substring(end)
        }
        if (path.startsWith("$STORAGE/", ignoreCase = true)) {
            val start = STORAGE.length + 1
            val end = path.indexOf('/', start).let { if (it < 0) path.length else it }
            val volume = path.substring(start, end)
            if (volume.isEmpty() || volume.equals("emulated", true) || volume.equals("self", true)) return null
            return path.substring(end)
        }
        for (root in SIMPLE_ROOTS) stripRoot(path, root)?.let { return it }
        return null
    }

    private fun stripRoot(path: String, root: String): String? = when {
        !path.startsWith(root, ignoreCase = true) -> null
        path.length == root.length -> ""
        path[root.length] == '/' -> path.substring(root.length)
        else -> null
    }
}
