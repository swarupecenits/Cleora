package com.swarupchanda.cleora.domain.classify

import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.MediaSource
import com.swarupchanda.cleora.domain.model.MessagingApp
import com.swarupchanda.cleora.domain.model.MessagingBucket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MediaClassifierTest {
    private fun source(relativePath: String?, name: String, kind: MediaKind = MediaKind.IMAGE, absolutePath: String? = null) =
        MediaClassifier.classify(relativePath, absolutePath, name, kind).source

    @Test
    fun `messaging wins over every other rule`() {
        val result = MediaClassifier.classify(
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent/",
            null,
            "Screenshot_2024.jpg",
            MediaKind.IMAGE,
        )
        assertEquals(MediaSource.MESSAGING, result.source)
        assertEquals(MessagingApp.WHATSAPP, result.messaging?.app)
        assertEquals(MessagingBucket.IMAGES, result.messaging?.bucket)
        assertEquals(true, result.messaging?.isSent)
    }

    @Test
    fun `screenshots by folder or name`() {
        assertEquals(MediaSource.SCREENSHOT, source("Pictures/Screenshots/", "a.png"))
        assertEquals(MediaSource.SCREENSHOT, source("DCIM/Screenshots/", "a.png"))
        assertEquals(MediaSource.SCREENSHOT, source("pictures/screenshot/", "a.png"))
        assertEquals(MediaSource.SCREENSHOT, source("DCIM/Camera/", "Screenshot_20240101-101010.png"))
        assertEquals(MediaSource.SCREENSHOT, source("Pictures/", "Screenshot 2024-01-01 at 10.10.10.png"))
        assertEquals(MediaSource.OTHER, source("Pictures/ScreenshotsArchive/", "a.png"))
        assertNull(MediaClassifier.classify("Pictures/Screenshots/", null, "a.png", MediaKind.IMAGE).messaging)
    }

    @Test
    fun `screen recordings`() {
        assertEquals(MediaSource.SCREEN_RECORDING, source("Movies/ScreenRecords/", "a.mp4", MediaKind.VIDEO))
        assertEquals(MediaSource.SCREEN_RECORDING, source("DCIM/ScreenRecorder/", "a.mp4", MediaKind.VIDEO))
        assertEquals(MediaSource.SCREEN_RECORDING, source("Movies/Screen recordings/", "a.mp4", MediaKind.VIDEO))
        assertEquals(MediaSource.SCREEN_RECORDING, source("DCIM/Screen recordings/", "a.mp4", MediaKind.VIDEO))
        assertEquals(MediaSource.SCREEN_RECORDING, source("Movies/", "Screen_Recording_20240101.mp4", MediaKind.VIDEO))
        assertEquals(MediaSource.SCREEN_RECORDING, source("Movies/", "screen-20240101-101010.mp4", MediaKind.VIDEO))
        assertEquals(MediaSource.SCREEN_RECORDING, source("Pictures/Screenshots/", "rec.mp4", MediaKind.VIDEO))
        assertEquals(MediaSource.OTHER, source("Movies/", "holiday.mp4", MediaKind.VIDEO))
    }

    @Test
    fun `camera folders`() {
        assertEquals(MediaSource.CAMERA, source("DCIM/Camera/", "IMG_1.jpg"))
        assertEquals(MediaSource.CAMERA, source("DCIM/Camera/", "VID_1.mp4", MediaKind.VIDEO))
        assertEquals(MediaSource.CAMERA, source("DCIM/100ANDRO/", "DSC_1.jpg"))
        assertEquals(MediaSource.CAMERA, source("DCIM/100MEDIA/", "IMAG1.jpg"))
        assertEquals(MediaSource.CAMERA, source("DCIM/OpenCamera/", "IMG_1.jpg"))
        assertEquals(MediaSource.CAMERA, source("DCIM/101MSDCF/", "DSC_1.jpg"))
        assertEquals(MediaSource.CAMERA, source("DCIM/GCam/", "PXL_1.jpg"))
        assertEquals(MediaSource.CAMERA, source("dcim/camera", "IMG_1.jpg"))
        assertEquals(MediaSource.OTHER, source("DCIM/Facebook/", "fb.jpg"))
        assertEquals(MediaSource.OTHER, source("DCIM/Camera/", "rec.m4a", MediaKind.AUDIO))
        assertEquals(MediaSource.OTHER, source("Pictures/Camera/", "IMG_1.jpg"))
    }

    @Test
    fun `downloads`() {
        assertEquals(MediaSource.DOWNLOAD, source("Download/", "a.jpg"))
        assertEquals(MediaSource.DOWNLOAD, source("Downloads/Browser/", "a.jpg"))
        assertEquals(MediaSource.DOWNLOAD, source("Download/Telegram/", "a.jpg"))
        assertEquals(MediaSource.OTHER, source("Documents/Download/", "a.jpg"))
    }

    @Test
    fun `falls back to the absolute path when the relative path is missing`() {
        assertEquals(MediaSource.CAMERA, source(null, "IMG_1.jpg", absolutePath = "/storage/emulated/0/DCIM/Camera/IMG_1.jpg"))
        assertEquals(MediaSource.DOWNLOAD, source("", "a.jpg", absolutePath = "/storage/1A2B-3C4D/Download/a.jpg"))
        assertEquals(
            MediaSource.MESSAGING,
            source(null, "s.jpg", absolutePath = "/storage/emulated/0/WhatsApp/Media/.Statuses/s.jpg"),
        )
        assertEquals(MediaSource.OTHER, source(null, "a.jpg"))
    }

    @Test
    fun `everything else is other`() {
        assertEquals(MediaSource.OTHER, source("Pictures/Instagram/", "a.jpg"))
        assertEquals(MediaSource.OTHER, source("Music/", "song.mp3", MediaKind.AUDIO))
        assertEquals(MediaSource.OTHER, source("", "a.jpg"))
    }
}
