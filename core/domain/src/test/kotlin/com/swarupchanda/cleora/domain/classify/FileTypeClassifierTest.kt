package com.swarupchanda.cleora.domain.classify

import com.swarupchanda.cleora.domain.model.FileType
import kotlin.test.Test
import kotlin.test.assertEquals

class FileTypeClassifierTest {
    @Test
    fun `extension is lower-case without the dot`() {
        assertEquals("jpg", FileTypeClassifier.extensionOf("IMG_1.JPG"))
        assertEquals("gz", FileTypeClassifier.extensionOf("backup.tar.gz"))
        assertEquals("pdf", FileTypeClassifier.extensionOf("Download/v1.2/report.pdf"))
        assertEquals("", FileTypeClassifier.extensionOf("README"))
        assertEquals("", FileTypeClassifier.extensionOf(".nomedia"))
        assertEquals("", FileTypeClassifier.extensionOf("trailing."))
        assertEquals("", FileTypeClassifier.extensionOf("folder.v2/file"))
        assertEquals("jpg", FileTypeClassifier.extensionOf(".hidden.jpg"))
    }

    @Test
    fun `classifies by extension`() {
        val expected = mapOf(
            "a.pdf" to FileType.PDF,
            "a.DOCX" to FileType.DOCUMENT,
            "a.txt" to FileType.DOCUMENT,
            "a.csv" to FileType.DOCUMENT,
            "a.pptx" to FileType.DOCUMENT,
            "a.epub" to FileType.DOCUMENT,
            "a.key" to FileType.DOCUMENT,
            "a.zip" to FileType.ARCHIVE,
            "a.7z" to FileType.ARCHIVE,
            "a.tgz" to FileType.ARCHIVE,
            "a.zst" to FileType.ARCHIVE,
            "a.apk" to FileType.APK,
            "a.xapk" to FileType.APK,
            "a.apkm" to FileType.APK,
            "a.heic" to FileType.IMAGE,
            "a.webp" to FileType.IMAGE,
            "a.mkv" to FileType.VIDEO,
            "a.3gp" to FileType.VIDEO,
            "a.opus" to FileType.AUDIO,
            "a.m4a" to FileType.AUDIO,
            "a.bin" to FileType.OTHER,
            "noextension" to FileType.OTHER,
        )
        for ((name, type) in expected) assertEquals(type, FileTypeClassifier.classify(name), name)
    }

    @Test
    fun `extension wins over mime type`() {
        assertEquals(FileType.APK, FileTypeClassifier.classify("app.apk", "application/zip"))
        assertEquals(FileType.PDF, FileTypeClassifier.classify("doc.pdf", "application/octet-stream"))
    }

    @Test
    fun `falls back to the mime type`() {
        assertEquals(FileType.IMAGE, FileTypeClassifier.classify("blob", "image/png"))
        assertEquals(FileType.VIDEO, FileTypeClassifier.classify("blob.dat", "Video/MP4"))
        assertEquals(FileType.AUDIO, FileTypeClassifier.classify("blob", "audio/ogg"))
        assertEquals(FileType.PDF, FileTypeClassifier.classify("blob", "application/pdf"))
        assertEquals(FileType.APK, FileTypeClassifier.classify("blob", "application/vnd.android.package-archive"))
        assertEquals(FileType.ARCHIVE, FileTypeClassifier.classify("blob", "application/zip"))
        assertEquals(FileType.DOCUMENT, FileTypeClassifier.classify("blob", "text/plain"))
        assertEquals(FileType.OTHER, FileTypeClassifier.classify("blob", "application/octet-stream"))
        assertEquals(FileType.OTHER, FileTypeClassifier.classify("blob", null))
    }
}
