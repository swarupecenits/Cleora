package com.swarupchanda.cleora.domain.cleanup

import com.swarupchanda.cleora.domain.DAY
import com.swarupchanda.cleora.domain.NOW
import com.swarupchanda.cleora.domain.file
import com.swarupchanda.cleora.domain.media
import com.swarupchanda.cleora.domain.model.CleanerSettings
import com.swarupchanda.cleora.domain.model.CleanupInput
import com.swarupchanda.cleora.domain.model.Confidence
import com.swarupchanda.cleora.domain.model.DuplicateGroup
import com.swarupchanda.cleora.domain.model.FileItem
import com.swarupchanda.cleora.domain.model.FileType
import com.swarupchanda.cleora.domain.model.ItemKey
import com.swarupchanda.cleora.domain.model.MediaItem
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.MediaSource
import com.swarupchanda.cleora.domain.model.MessagingApp
import com.swarupchanda.cleora.domain.model.MessagingBucket
import com.swarupchanda.cleora.domain.model.MessagingInfo
import com.swarupchanda.cleora.domain.model.Recommendation
import com.swarupchanda.cleora.domain.model.RecommendationType
import com.swarupchanda.cleora.domain.model.SimilarGroup
import com.swarupchanda.cleora.domain.model.SimilarMember
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SmartCleanupPlannerTest {
    private val status = MessagingInfo(MessagingApp.WHATSAPP, MessagingBucket.STATUSES, isHidden = true)
    private val sent = MessagingInfo(MessagingApp.WHATSAPP, MessagingBucket.IMAGES, isSent = true, isHidden = true)
    private val received = MessagingInfo(MessagingApp.WHATSAPP, MessagingBucket.IMAGES)

    private fun plan(
        media: List<MediaItem> = emptyList(),
        files: List<FileItem> = emptyList(),
        duplicates: List<DuplicateGroup> = emptyList(),
        similar: List<SimilarGroup> = emptyList(),
        settings: CleanerSettings = CleanerSettings(),
    ) = SmartCleanupPlanner.plan(CleanupInput(media, files, duplicates, similar, settings, NOW))

    private fun List<Recommendation>.of(type: RecommendationType) = singleOrNull { it.type == type }

    private fun duplicateGroup(vararg items: MediaItem) = DuplicateGroup("hash${items[0].id}", items.toList(), items[0].id)

    private fun similarGroup(vararg items: MediaItem) = SimilarGroup(
        id = items[0].id,
        members = items.mapIndexed { i, item -> SimilarMember(item, if (i == 0) 100 else 90) },
        suggestedKeeperId = items[0].id,
        isBurst = false,
    )

    @Test
    fun `nothing to suggest`() {
        assertEquals(emptyList(), plan())
        assertEquals(emptyList(), plan(media = listOf(media(1), media(2, source = MediaSource.SCREENSHOT))))
    }

    @Test
    fun `duplicates suggest every copy but the keeper`() {
        val keeper = media(1, sizeBytes = 100)
        val copyA = media(2, sizeBytes = 100)
        val copyB = media(3, sizeBytes = 100)
        val result = plan(media = listOf(keeper, copyA, copyB), duplicates = listOf(duplicateGroup(keeper, copyA, copyB)))
        val duplicates = result.of(RecommendationType.DUPLICATES)!!
        assertEquals(listOf(ItemKey.media(2), ItemKey.media(3)), duplicates.itemKeys)
        assertEquals(200, duplicates.bytes)
        assertEquals(Confidence.HIGH, duplicates.confidence)
    }

    @Test
    fun `statuses from media and files are high confidence`() {
        val statusMedia = media(1, source = MediaSource.MESSAGING, messaging = status, sizeBytes = 300)
        val statusFile = file("/storage/emulated/0/WhatsApp/Media/.Statuses/a.mp4", sizeBytes = 700, type = FileType.VIDEO, messaging = status)
        val rec = plan(media = listOf(statusMedia), files = listOf(statusFile)).of(RecommendationType.MESSAGING_STATUSES)!!
        assertEquals(listOf(statusFile.key, ItemKey.media(1)), rec.itemKeys)
        assertEquals(1_000, rec.bytes)
        assertEquals(Confidence.HIGH, rec.confidence)
    }

    @Test
    fun `screenshots older than the setting`() {
        val settings = CleanerSettings(oldScreenshotDays = 30)
        val old = media(1, source = MediaSource.SCREENSHOT, captureMillis = NOW - 31 * DAY)
        val boundary = media(2, source = MediaSource.SCREENSHOT, captureMillis = NOW - 30 * DAY)
        val recent = media(3, source = MediaSource.SCREENSHOT, captureMillis = NOW - DAY)
        val oldCamera = media(4, source = MediaSource.CAMERA, captureMillis = NOW - 400 * DAY)
        val rec = plan(media = listOf(old, boundary, recent, oldCamera), settings = settings).of(RecommendationType.OLD_SCREENSHOTS)!!
        assertEquals(listOf(ItemKey.media(1)), rec.itemKeys)
        assertEquals(Confidence.HIGH, rec.confidence)
    }

    @Test
    fun `installer files`() {
        val apk = file("/storage/emulated/0/Download/app.apk", type = FileType.APK)
        val zip = file("/storage/emulated/0/Download/a.zip", type = FileType.ARCHIVE)
        val rec = plan(files = listOf(apk, zip)).of(RecommendationType.INSTALLER_FILES)!!
        assertEquals(listOf(apk.key), rec.itemKeys)
        assertEquals(Confidence.REVIEW, rec.confidence)
    }

    @Test
    fun `sent messaging media`() {
        val sentMedia = media(1, source = MediaSource.MESSAGING, messaging = sent)
        val receivedMedia = media(2, source = MediaSource.MESSAGING, messaging = received)
        val sentFile = file("/storage/emulated/0/WhatsApp/Media/WhatsApp Documents/Sent/a.pdf", type = FileType.PDF, messaging = sent)
        val rec = plan(media = listOf(sentMedia, receivedMedia), files = listOf(sentFile)).of(RecommendationType.MESSAGING_SENT)!!
        assertEquals(setOf(ItemKey.media(1), sentFile.key), rec.itemKeys.toSet())
        assertEquals(Confidence.REVIEW, rec.confidence)
    }

    @Test
    fun `similar photos suggest every member but the keeper`() {
        val keeper = media(1)
        val other = media(2)
        val rec = plan(media = listOf(keeper, other), similar = listOf(similarGroup(keeper, other))).of(RecommendationType.SIMILAR_PHOTOS)!!
        assertEquals(listOf(ItemKey.media(2)), rec.itemKeys)
        assertEquals(Confidence.REVIEW, rec.confidence)
    }

    @Test
    fun `large videos older than a year`() {
        val threshold = CleanerSettings().largeVideoThresholdBytes
        val match = media(1, kind = MediaKind.VIDEO, sizeBytes = threshold, captureMillis = NOW - 366 * DAY)
        val small = media(2, kind = MediaKind.VIDEO, sizeBytes = threshold - 1, captureMillis = NOW - 400 * DAY)
        val recent = media(3, kind = MediaKind.VIDEO, sizeBytes = threshold * 2, captureMillis = NOW - 300 * DAY)
        val photo = media(4, kind = MediaKind.IMAGE, sizeBytes = threshold * 2, captureMillis = NOW - 400 * DAY)
        val hiddenVideo = file("/storage/emulated/0/Movies/.private/v.mp4", sizeBytes = threshold, modifiedMillis = NOW - 500 * DAY, type = FileType.VIDEO)
        val rec = plan(media = listOf(match, small, recent, photo), files = listOf(hiddenVideo)).of(RecommendationType.LARGE_OLD_VIDEOS)!!
        assertEquals(setOf(ItemKey.media(1), hiddenVideo.key), rec.itemKeys.toSet())
    }

    @Test
    fun `downloads untouched for 90 days`() {
        val oldMedia = media(1, source = MediaSource.DOWNLOAD, relativePath = "Download/", captureMillis = NOW - 100 * DAY)
        val newMedia = media(2, source = MediaSource.DOWNLOAD, relativePath = "Download/", captureMillis = NOW - 10 * DAY)
        val oldFile = file("/storage/emulated/0/Download/report.pdf", modifiedMillis = NOW - 91 * DAY, type = FileType.PDF)
        val boundaryFile = file("/storage/emulated/0/Download/b.pdf", modifiedMillis = NOW - 90 * DAY, type = FileType.PDF)
        val oldElsewhere = file("/storage/emulated/0/Documents/c.pdf", modifiedMillis = NOW - 500 * DAY, type = FileType.PDF)
        val treeFile = file("/x", modifiedMillis = NOW - 200 * DAY).copy(path = null, location = "Download/Telegram", key = ItemKey.document("doc1"))
        val rec = plan(media = listOf(oldMedia, newMedia), files = listOf(oldFile, boundaryFile, oldElsewhere, treeFile))
            .of(RecommendationType.OLD_DOWNLOADS)!!
        assertEquals(setOf(ItemKey.media(1), oldFile.key, treeFile.key), rec.itemKeys.toSet())
        assertEquals(Confidence.REVIEW, rec.confidence)
    }

    @Test
    fun `each item is suggested once by the highest priority rule`() {
        val keeper = media(1)
        // A duplicate copy that is also an old screenshot and part of a similar group.
        val copy = media(2, source = MediaSource.SCREENSHOT, captureMillis = NOW - 100 * DAY)
        // An old screenshot that is also a similar photo.
        val screenshot = media(3, source = MediaSource.SCREENSHOT, captureMillis = NOW - 100 * DAY)
        // An old downloaded APK is an installer, not an old download.
        val apk = file("/storage/emulated/0/Download/app.apk", modifiedMillis = NOW - 200 * DAY, type = FileType.APK)
        val result = plan(
            media = listOf(keeper, copy, screenshot),
            files = listOf(apk),
            duplicates = listOf(duplicateGroup(keeper, copy)),
            similar = listOf(similarGroup(keeper, copy, screenshot)),
        )
        assertEquals(listOf(ItemKey.media(2)), result.of(RecommendationType.DUPLICATES)!!.itemKeys)
        assertEquals(listOf(ItemKey.media(3)), result.of(RecommendationType.OLD_SCREENSHOTS)!!.itemKeys)
        assertEquals(listOf(apk.key), result.of(RecommendationType.INSTALLER_FILES)!!.itemKeys)
        assertNull(result.of(RecommendationType.SIMILAR_PHOTOS))
        assertNull(result.of(RecommendationType.OLD_DOWNLOADS))
        val keys = result.flatMap { it.itemKeys }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `favourites are never suggested`() {
        val keeper = media(1)
        val favoriteCopy = media(2, favorite = true)
        val favoriteScreenshot = media(3, source = MediaSource.SCREENSHOT, captureMillis = NOW - 100 * DAY, favorite = true)
        // The same favourite as a file record found by the file walk.
        val favoriteFile = file("/storage/emulated/0/Download/fav.apk", type = FileType.APK, mediaId = 3)
        // A group copy of a favourite that is stale (not flagged) in the group itself.
        val staleCopy = media(4)
        val favoriteFour = media(4, favorite = true)
        val result = plan(
            media = listOf(keeper, favoriteCopy, favoriteScreenshot, favoriteFour),
            files = listOf(favoriteFile),
            duplicates = listOf(duplicateGroup(keeper, favoriteCopy, staleCopy)),
        )
        assertEquals(emptyList(), result)
    }

    @Test
    fun `files mirroring known media are skipped`() {
        val video = media(1, kind = MediaKind.VIDEO, sizeBytes = 1, captureMillis = NOW - DAY)
        val mirror = file("/storage/emulated/0/Download/v.apk", type = FileType.APK, mediaId = 1)
        val unrelated = file("/storage/emulated/0/Download/w.apk", type = FileType.APK, mediaId = 99)
        val rec = plan(media = listOf(video), files = listOf(mirror, unrelated)).of(RecommendationType.INSTALLER_FILES)!!
        assertEquals(listOf(unrelated.key), rec.itemKeys)
    }

    @Test
    fun `high confidence first, then by bytes`() {
        val screenshot = media(1, source = MediaSource.SCREENSHOT, captureMillis = NOW - 100 * DAY, sizeBytes = 10)
        val statusMedia = media(2, source = MediaSource.MESSAGING, messaging = status, sizeBytes = 20)
        val bigApk = file("/storage/emulated/0/Download/big.apk", type = FileType.APK, sizeBytes = 5_000)
        val sentMedia = media(3, source = MediaSource.MESSAGING, messaging = sent, sizeBytes = 1_000)
        val result = plan(media = listOf(screenshot, statusMedia, sentMedia), files = listOf(bigApk))
        assertEquals(
            listOf(
                RecommendationType.MESSAGING_STATUSES,
                RecommendationType.OLD_SCREENSHOTS,
                RecommendationType.INSTALLER_FILES,
                RecommendationType.MESSAGING_SENT,
            ),
            result.map { it.type },
        )
        assertEquals(30, SmartCleanupPlanner.recoverableBytes(result))
    }

    @Test
    fun `item keys are listed largest first`() {
        val apks = listOf(10L, 30L, 20L).mapIndexed { i, size ->
            file("/storage/emulated/0/Download/$i.apk", type = FileType.APK, sizeBytes = size)
        }
        val rec = plan(files = apks).of(RecommendationType.INSTALLER_FILES)!!
        assertEquals(listOf(apks[1].key, apks[2].key, apks[0].key), rec.itemKeys)
        assertEquals(60, rec.bytes)
        assertEquals(3, rec.count)
    }

    @Test
    fun `recoverable bytes only counts high confidence suggestions`() {
        val recommendations = listOf(
            Recommendation(RecommendationType.DUPLICATES, listOf("m:1"), 100, Confidence.HIGH),
            Recommendation(RecommendationType.OLD_SCREENSHOTS, listOf("m:2"), 50, Confidence.HIGH),
            Recommendation(RecommendationType.SIMILAR_PHOTOS, listOf("m:3"), 1_000, Confidence.REVIEW),
        )
        assertEquals(150, SmartCleanupPlanner.recoverableBytes(recommendations))
        assertEquals(0, SmartCleanupPlanner.recoverableBytes(emptyList()))
        assertTrue(plan().isEmpty())
    }
}
