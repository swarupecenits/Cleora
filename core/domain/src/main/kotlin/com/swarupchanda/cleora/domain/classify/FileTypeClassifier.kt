package com.swarupchanda.cleora.domain.classify

import com.swarupchanda.cleora.domain.model.FileType

object FileTypeClassifier {
    private val DOCUMENT = setOf(
        "doc", "docx", "odt", "rtf", "txt", "md", "xls", "xlsx", "ods", "csv",
        "ppt", "pptx", "odp", "epub", "pages", "numbers", "key",
    )
    private val ARCHIVE = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst")
    private val APK = setOf("apk", "apks", "xapk", "apkm")
    private val IMAGE = setOf(
        "jpg", "jpeg", "jpe", "png", "gif", "webp", "heic", "heif", "avif", "bmp", "tif", "tiff",
        "dng", "raw", "cr2", "cr3", "nef", "arw", "orf", "rw2", "jxl", "ico", "svg",
    )
    private val VIDEO = setOf(
        "mp4", "m4v", "mkv", "webm", "3gp", "3g2", "mov", "avi", "wmv", "flv", "mpg", "mpeg",
        "mts", "m2ts", "vob", "ogv",
    )
    private val AUDIO = setOf(
        "mp3", "m4a", "m4b", "aac", "wav", "flac", "ogg", "oga", "opus", "amr", "awb", "3ga",
        "mid", "midi", "wma", "aif", "aiff", "mka",
    )
    private val ARCHIVE_MIME = setOf(
        "application/zip", "application/x-zip-compressed", "application/x-7z-compressed",
        "application/x-rar-compressed", "application/vnd.rar", "application/x-tar", "application/gzip",
        "application/x-gzip", "application/x-bzip2", "application/x-xz", "application/zstd",
    )

    /** Lower-case extension without the dot; "" when there is none or the name is a dotfile like ".nomedia". */
    fun extensionOf(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        val nameStart = fileName.lastIndexOf('/') + 1
        if (dot <= nameStart || dot == fileName.length - 1) return ""
        return fileName.substring(dot + 1).lowercase()
    }

    fun classify(fileName: String, mimeType: String? = null): FileType {
        val extension = extensionOf(fileName)
        when (extension) {
            "pdf" -> return FileType.PDF
            in DOCUMENT -> return FileType.DOCUMENT
            in ARCHIVE -> return FileType.ARCHIVE
            in APK -> return FileType.APK
            in IMAGE -> return FileType.IMAGE
            in VIDEO -> return FileType.VIDEO
            in AUDIO -> return FileType.AUDIO
        }
        return mimeType?.let(::classifyMime) ?: FileType.OTHER
    }

    private fun classifyMime(mimeType: String): FileType? {
        val mime = mimeType.trim().lowercase()
        return when {
            mime.startsWith("image/") -> FileType.IMAGE
            mime.startsWith("video/") -> FileType.VIDEO
            mime.startsWith("audio/") -> FileType.AUDIO
            mime == "application/pdf" -> FileType.PDF
            mime == "application/vnd.android.package-archive" -> FileType.APK
            mime in ARCHIVE_MIME -> FileType.ARCHIVE
            mime.startsWith("text/") ||
                mime == "application/msword" ||
                mime == "application/rtf" ||
                mime == "application/epub+zip" ||
                mime.startsWith("application/vnd.openxmlformats-officedocument.") ||
                mime.startsWith("application/vnd.oasis.opendocument.") ||
                mime.startsWith("application/vnd.ms-excel") ||
                mime.startsWith("application/vnd.ms-powerpoint") -> FileType.DOCUMENT
            else -> null
        }
    }
}
