package com.swarupchanda.cleora.domain.classify

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StoragePathsTest {
    @Test
    fun `strips known volume roots`() {
        assertEquals("DCIM/Camera/a.jpg", StoragePaths.relativeFromAbsolute("/storage/emulated/0/DCIM/Camera/a.jpg"))
        assertEquals("Download/a.pdf", StoragePaths.relativeFromAbsolute("/storage/emulated/10/Download/a.pdf"))
        assertEquals("DCIM/a.jpg", StoragePaths.relativeFromAbsolute("/storage/1A2B-3C4D/DCIM/a.jpg"))
        assertEquals("Download/a.pdf", StoragePaths.relativeFromAbsolute("/sdcard/Download/a.pdf"))
        assertEquals("Download/a.pdf", StoragePaths.relativeFromAbsolute("/mnt/sdcard/Download/a.pdf"))
        assertEquals("Music/a.mp3", StoragePaths.relativeFromAbsolute("/storage/self/primary/Music/a.mp3"))
        assertEquals("DCIM/Camera/", StoragePaths.relativeFromAbsolute("/storage/emulated/0/DCIM/Camera/"))
        assertEquals("", StoragePaths.relativeFromAbsolute("/storage/emulated/0"))
    }

    @Test
    fun `unknown roots give null`() {
        assertNull(StoragePaths.relativeFromAbsolute("/data/data/com.app/files/a.txt"))
        assertNull(StoragePaths.relativeFromAbsolute("/storage/emulated/legacy/a.jpg"))
        assertNull(StoragePaths.relativeFromAbsolute("/sdcard2/a.jpg"))
        assertNull(StoragePaths.relativeFromAbsolute("DCIM/Camera/a.jpg"))
        assertNull(StoragePaths.relativeFromAbsolute("/storage/"))
    }

    @Test
    fun `downloads in every path form`() {
        assertTrue(StoragePaths.isInDownloads("Download/a.pdf"))
        assertTrue(StoragePaths.isInDownloads("Downloads/Telegram/a.pdf"))
        assertTrue(StoragePaths.isInDownloads("download/"))
        assertTrue(StoragePaths.isInDownloads("/storage/emulated/0/Download/a.pdf"))
        assertTrue(StoragePaths.isInDownloads("/storage/1A2B-3C4D/Download/a.pdf"))
        assertTrue(StoragePaths.isInDownloads("primary:Download/a.pdf"))
        assertTrue(StoragePaths.isInDownloads("/Download/a.pdf"))
        assertFalse(StoragePaths.isInDownloads("Documents/Download/a.pdf"))
        assertFalse(StoragePaths.isInDownloads("DownloadsBackup/a.pdf"))
        assertFalse(StoragePaths.isInDownloads("/storage/emulated/0/DCIM/a.jpg"))
        assertFalse(StoragePaths.isInDownloads(""))
    }

    @Test
    fun `parent label`() {
        assertEquals("Download/Telegram", StoragePaths.parentLabel("Download/Telegram/x.pdf"))
        assertEquals("DCIM/Camera", StoragePaths.parentLabel("DCIM/Camera/"))
        assertEquals("Download/Telegram", StoragePaths.parentLabel("/storage/emulated/0/Download/Telegram/x.pdf"))
        assertEquals("Download", StoragePaths.parentLabel("primary:Download/x.pdf"))
        assertEquals("", StoragePaths.parentLabel("x.pdf"))
    }
}
