package com.swarupchanda.cleora.domain.classify

import com.swarupchanda.cleora.domain.model.MessagingApp
import com.swarupchanda.cleora.domain.model.MessagingBucket
import com.swarupchanda.cleora.domain.model.MessagingInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MessagingPathsTest {
    private fun detect(path: String): MessagingInfo = requireNotNull(MessagingPaths.detect(path)) { "Not detected: $path" }

    @Test
    fun `modern WhatsApp sent image`() {
        val info = detect("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent/x.jpg")
        assertEquals(MessagingInfo(MessagingApp.WHATSAPP, MessagingBucket.IMAGES, isSent = true, isHidden = true), info)
    }

    @Test
    fun `received WhatsApp image is neither sent nor hidden`() {
        val info = detect("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/IMG-20240101-WA0001.jpg")
        assertEquals(MessagingInfo(MessagingApp.WHATSAPP, MessagingBucket.IMAGES), info)
    }

    @Test
    fun `legacy absolute status path`() {
        val info = detect("/storage/emulated/0/WhatsApp/Media/.Statuses/a.mp4")
        assertEquals(MessagingInfo(MessagingApp.WHATSAPP, MessagingBucket.STATUSES, isHidden = true), info)
    }

    @Test
    fun `SAF document ids are understood`() {
        val info = detect("primary:Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/Sent/v.mp4")
        assertEquals(MessagingInfo(MessagingApp.WHATSAPP, MessagingBucket.VIDEOS, isSent = true, isHidden = true), info)
        // A status folder document id without a trailing slash is still the folder itself.
        assertEquals(MessagingBucket.STATUSES, detect("primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses").bucket)
    }

    @Test
    fun `every WhatsApp bucket is mapped`() {
        val expected = mapOf(
            "WhatsApp Images" to MessagingBucket.IMAGES,
            "WhatsApp Video" to MessagingBucket.VIDEOS,
            "WhatsApp Animated Gifs" to MessagingBucket.GIFS,
            "WhatsApp Voice Notes" to MessagingBucket.VOICE_NOTES,
            "WhatsApp Video Notes" to MessagingBucket.VIDEO_NOTES,
            "WhatsApp Audio" to MessagingBucket.AUDIO,
            "WhatsApp Documents" to MessagingBucket.DOCUMENTS,
            "WhatsApp Stickers" to MessagingBucket.STICKERS,
            ".Statuses" to MessagingBucket.STATUSES,
            "WhatsApp Profile Photos" to MessagingBucket.PROFILE_PHOTOS,
            "WallPaper" to MessagingBucket.OTHER,
        )
        for ((folder, bucket) in expected) {
            assertEquals(bucket, detect("WhatsApp/Media/$folder/file.bin").bucket, folder)
            assertEquals(bucket, detect("Android/media/com.whatsapp/WhatsApp/Media/$folder/").bucket, folder)
        }
    }

    @Test
    fun `hidden folders`() {
        assertTrue(detect("WhatsApp/Media/WhatsApp Stickers/s.webp").isHidden)
        assertTrue(detect("WhatsApp/Media/WhatsApp Voice Notes/202401/PTT-1.opus").isHidden)
        assertTrue(detect("WhatsApp/Media/WhatsApp Images/Private/p.jpg").isHidden)
        assertTrue(detect("WhatsApp/Media/WhatsApp Documents/.trash/d.pdf").isHidden)
        assertFalse(detect("WhatsApp/Media/WhatsApp Documents/d.pdf").isHidden)
        assertFalse(detect("WhatsApp/Media/WhatsApp Video/v.mp4").isHidden)
        // A dot file name is not a dot folder.
        assertFalse(detect("WhatsApp/Media/WhatsApp Documents/.nomedia").isHidden)
    }

    @Test
    fun `sent only counts directly under a bucket`() {
        assertFalse(detect("WhatsApp/Media/WhatsApp Images/Old/Sent/x.jpg").isSent)
        assertFalse(detect("WhatsApp/Media/Sent/x.jpg").isSent)
        assertTrue(detect("whatsapp/media/whatsapp images/sent/x.jpg").isSent)
    }

    @Test
    fun `WhatsApp Business uses its own folder names`() {
        val modern = detect("Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Images/Sent/x.jpg")
        assertEquals(MessagingInfo(MessagingApp.WHATSAPP_BUSINESS, MessagingBucket.IMAGES, isSent = true, isHidden = true), modern)
        val legacy = detect("/sdcard/WhatsApp Business/Media/WhatsApp Business Voice Notes/1/a.opus")
        assertEquals(MessagingApp.WHATSAPP_BUSINESS, legacy.app)
        assertEquals(MessagingBucket.VOICE_NOTES, legacy.bucket)
        assertEquals(MessagingBucket.STATUSES, detect("WhatsApp Business/Media/.Statuses/s.jpg").bucket)
    }

    @Test
    fun `Telegram root and modern folders`() {
        val legacy = detect("Telegram/Telegram Images/123.jpg")
        assertEquals(MessagingInfo(MessagingApp.TELEGRAM, MessagingBucket.IMAGES), legacy)
        val modern = detect("/storage/emulated/0/Android/media/org.telegram.messenger/Telegram/Telegram Video/v.mp4")
        assertEquals(MessagingInfo(MessagingApp.TELEGRAM, MessagingBucket.VIDEOS), modern)
        assertEquals(MessagingBucket.DOCUMENTS, detect("Telegram/Telegram Documents/a.pdf").bucket)
        assertEquals(MessagingBucket.AUDIO, detect("Telegram/Telegram Audio/a.ogg").bucket)
        assertEquals(MessagingBucket.STICKERS, detect("Telegram/Telegram Stickers/a.webp").bucket)
        assertEquals(MessagingBucket.STICKERS, detect("Telegram/Telegram Sticker/a.webp").bucket)
        assertTrue(detect("Telegram/Telegram Stickers/a.webp").isHidden)
    }

    @Test
    fun `Telegram saves in Downloads are not messaging media`() {
        assertNull(MessagingPaths.detect("Download/Telegram/report.pdf"))
    }

    @Test
    fun `Signal export folders`() {
        assertEquals(MessagingInfo(MessagingApp.SIGNAL, MessagingBucket.IMAGES), detect("Pictures/Signal/signal-2024.jpg"))
        assertEquals(MessagingBucket.VIDEOS, detect("Movies/Signal/clip.mp4").bucket)
        assertEquals(MessagingBucket.OTHER, detect("Signal/Backups/signal-2024.backup").bucket)
        assertEquals(MessagingApp.SIGNAL, detect("Signal/").app)
    }

    @Test
    fun `unrelated paths are not messaging`() {
        assertNull(MessagingPaths.detect("DCIM/Camera/IMG_1.jpg"))
        assertNull(MessagingPaths.detect("Pictures/WhatsApp.jpg"))
        assertNull(MessagingPaths.detect("Documents/Signal"))
        assertNull(MessagingPaths.detect("WhatsApp/Databases/msgstore.db.crypt14"))
        assertNull(MessagingPaths.detect(""))
    }

    @Test
    fun `grantable roots list modern locations first`() {
        val roots = MessagingPaths.grantableRoots
        assertEquals(
            listOf(
                MessagingRoot(MessagingApp.WHATSAPP, "Android/media/com.whatsapp/WhatsApp/Media"),
                MessagingRoot(MessagingApp.WHATSAPP_BUSINESS, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media"),
                MessagingRoot(MessagingApp.TELEGRAM, "Android/media/org.telegram.messenger/Telegram"),
                MessagingRoot(MessagingApp.WHATSAPP, "WhatsApp/Media"),
                MessagingRoot(MessagingApp.WHATSAPP_BUSINESS, "WhatsApp Business/Media"),
                MessagingRoot(MessagingApp.TELEGRAM, "Telegram"),
            ),
            roots,
        )
        for (root in roots) assertEquals(root.app, MessagingPaths.detect(root.relativePath)?.app, root.relativePath)
    }
}
