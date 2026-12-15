package com.swarupchanda.cleora.data.files

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FileSystemSourceTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun markerFilesAreNeverListedButHiddenMessagingFoldersAre() {
        val media = File(folder.root, "Android/media/com.whatsapp/WhatsApp/Media")
        val sent = File(media, "WhatsApp Images/Sent").apply { mkdirs() }
        // Deleting .nomedia would push every sent copy into the gallery, so it must never be offered for cleaning.
        File(sent, ".nomedia").writeText("hidden")
        File(sent, ".trashed-1700000000-IMG-2.jpg").writeBytes(ByteArray(16))
        File(sent, "IMG-1.jpg").writeBytes(ByteArray(16))
        File(media, ".Statuses").mkdirs()
        File(media, ".Statuses/status.jpg").writeBytes(ByteArray(16))
        File(folder.root, ".hidden").mkdirs()
        File(folder.root, ".hidden/secret.txt").writeText("not walked without hidden files")

        val found = mutableListOf<String>()
        FileSystemSource().walk(folder.root, includeHidden = false, isActive = { true }, onDirectory = {}) { found += it.relativePath }

        assertEquals(
            listOf(
                "Android/media/com.whatsapp/WhatsApp/Media/.Statuses/status.jpg",
                "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent/IMG-1.jpg",
            ),
            found.sorted(),
        )
    }
}
