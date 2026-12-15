package com.swarupchanda.cleora.domain.duplicates

import com.swarupchanda.cleora.domain.media
import com.swarupchanda.cleora.domain.model.MediaSource
import com.swarupchanda.cleora.domain.model.MessagingApp
import com.swarupchanda.cleora.domain.model.MessagingBucket
import com.swarupchanda.cleora.domain.model.MessagingInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class KeeperPolicyTest {
    private val received = MessagingInfo(MessagingApp.WHATSAPP, MessagingBucket.IMAGES)
    private val sent = MessagingInfo(MessagingApp.WHATSAPP, MessagingBucket.IMAGES, isSent = true, isHidden = true)
    private val hidden = MessagingInfo(MessagingApp.WHATSAPP, MessagingBucket.STATUSES, isHidden = true)

    @Test
    fun `source rank orders copies`() {
        val items = listOf(
            media(1, source = MediaSource.MESSAGING, messaging = hidden),
            media(2, source = MediaSource.MESSAGING, messaging = sent),
            media(3, source = MediaSource.MESSAGING, messaging = received),
            media(4, source = MediaSource.DOWNLOAD),
            media(5, source = MediaSource.SCREENSHOT),
            media(6, source = MediaSource.OTHER),
            media(7, source = MediaSource.CAMERA),
        )
        assertEquals(listOf(7L, 6L, 5L, 4L, 3L, 2L, 1L), items.sortedWith(KeeperPolicy.comparator).map { it.id })
    }

    @Test
    fun `screenshots and screen recordings rank the same`() {
        val recording = media(1, source = MediaSource.SCREEN_RECORDING, dateAddedMillis = 100)
        val screenshot = media(2, source = MediaSource.SCREENSHOT, dateAddedMillis = 200)
        assertEquals(1, KeeperPolicy.chooseKeeper(listOf(screenshot, recording)).id)
    }

    @Test
    fun `favourites always win`() {
        val favorite = media(1, source = MediaSource.MESSAGING, messaging = hidden, favorite = true)
        val camera = media(2, source = MediaSource.CAMERA)
        assertEquals(1, KeeperPolicy.chooseKeeper(listOf(camera, favorite)).id)
    }

    @Test
    fun `ties fall back to date added, path length and id`() {
        val newer = media(1, dateAddedMillis = 2_000)
        val older = media(2, dateAddedMillis = 1_000)
        assertEquals(2, KeeperPolicy.chooseKeeper(listOf(newer, older)).id)

        val deep = media(3, relativePath = "DCIM/Camera/Backup/", dateAddedMillis = 1_000)
        val shallow = media(4, relativePath = "DCIM/Camera/", dateAddedMillis = 1_000)
        assertEquals(4, KeeperPolicy.chooseKeeper(listOf(deep, shallow)).id)

        val second = media(6, dateAddedMillis = 1_000)
        val first = media(5, dateAddedMillis = 1_000)
        assertEquals(5, KeeperPolicy.chooseKeeper(listOf(second, first)).id)
    }

    @Test
    fun `choosing from nothing fails`() {
        assertFailsWith<IllegalArgumentException> { KeeperPolicy.chooseKeeper(emptyList()) }
    }
}
