package com.swarupchanda.cleora.data.repository

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import com.swarupchanda.cleora.data.local.CleoraDatabase
import com.swarupchanda.cleora.data.local.MediaEntity
import com.swarupchanda.cleora.data.prefs.SettingsRepository
import com.swarupchanda.cleora.di.Clock
import com.swarupchanda.cleora.domain.model.MediaKind
import com.swarupchanda.cleora.domain.model.MediaSource
import com.swarupchanda.cleora.domain.model.SwipeDecision
import com.swarupchanda.cleora.domain.model.SwipeFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SwipeRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var db: CleoraDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var repository: SwipeRepository
    private val storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), CleoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val store = PreferenceDataStoreFactory.create(scope = storeScope) { File(folder.root, "settings.preferences_pb") }
        settings = SettingsRepository(store)
        repository = SwipeRepository(db.swipeDao(), db.mediaDao(), settings, Clock { 1_000L })
    }

    @After
    fun tearDown() {
        db.close()
        storeScope.cancel()
    }

    @Test
    fun excludedFolderFillingTheFirstPageDoesNotEndTheSession() = runTest {
        // The newest photos all live in an excluded folder, so a LIMIT applied before the exclusion would return nothing.
        val hidden = (1L..6L).map { photo(it, "DCIM/Private/", capture = 10_000 + it) }
        val camera = (7L..9L).map { photo(it, "DCIM/Camera/", capture = it) }
        db.mediaDao().upsert(hidden + camera)
        settings.update { it.copy(excludedFolders = setOf("/DCIM/Private/")) }

        val session = repository.start(SwipeFilter.NEWEST)

        assertEquals(listOf(9L, 8L), repository.nextBatch(session, SwipeFilter.NEWEST, limit = 2).map { it.id })
        assertEquals(3, repository.remaining(session, SwipeFilter.NEWEST))
        assertEquals(3, repository.countFor(SwipeFilter.NEWEST))
    }

    @Test
    fun exclusionsMatchWholeSegmentsAndRealExtensionsOnly() = runTest {
        db.mediaDao().upsert(
            listOf(
                photo(1, "Pictures/My_Folder/"),
                photo(2, "Pictures/My_Folder/Sub/"),
                photo(3, "Pictures/MyXFolder/"), // '_' must not act as a LIKE wildcard
                photo(4, "Pictures/My_Folder2/"), // shares a prefix but is another folder
                photo(5, "Pictures/", name = "SHOT.PNG"),
                photo(6, "Pictures/", name = ".png"), // a dot-file, not a .png image
                photo(7, "Pictures/", name = "photo.jpg"),
            ),
        )
        settings.update { it.copy(excludedFolders = setOf("pictures/my_folder"), excludedExtensions = setOf(".png")) }

        val session = repository.start(SwipeFilter.OLDEST)

        assertEquals(listOf(3L, 4L, 6L, 7L), repository.nextBatch(session, SwipeFilter.OLDEST, limit = 50).map { it.id })
    }

    @Test
    fun decisionsCanBeUndoneAndMovedBackToKeep() = runTest {
        db.mediaDao().upsert((1L..4L).map { photo(it, "DCIM/Camera/", capture = it, size = it * 1_000) })
        val session = repository.start(SwipeFilter.OLDEST)
        val batch = repository.nextBatch(session, SwipeFilter.OLDEST, limit = 4)

        repository.decide(session, batch[0], SwipeDecision.DELETE)
        repository.decide(session, batch[1], SwipeDecision.KEEP)
        repository.decide(session, batch[2], SwipeDecision.DELETE)
        // Deciding the same photo again replaces the earlier decision instead of counting it twice.
        repository.decide(session, batch[2], SwipeDecision.DELETE)

        assertEquals(listOf(3L, 1L), repository.marked(session).first().map { it.id })
        assertEquals(listOf(4L), repository.nextBatch(session, SwipeFilter.OLDEST, limit = 4).map { it.id })

        assertEquals(3L, repository.undo(session))
        assertEquals(listOf(3L, 4L), repository.nextBatch(session, SwipeFilter.OLDEST, limit = 4).map { it.id })

        repository.keep(session, listOf(1L))
        assertEquals(emptyList<Long>(), repository.marked(session).first().map { it.id })
        val summary = repository.session(session).first()!!
        assertEquals(2, summary.keptCount)
        assertEquals(0, summary.markedCount)
    }

    private fun photo(id: Long, path: String, name: String = "IMG_$id.jpg", capture: Long = id, size: Long = 100_000L) = MediaEntity(
        id = id,
        uri = "content://media/external/images/media/$id",
        kind = MediaKind.IMAGE.ordinal,
        displayName = name,
        relativePath = path,
        absolutePath = "/storage/emulated/0/$path$name",
        volume = "external_primary",
        bucketName = null,
        mimeType = "image/jpeg",
        size = size,
        dateTaken = capture,
        dateModified = capture,
        dateAdded = capture,
        captureTime = capture,
        width = 1000,
        height = 750,
        duration = 0,
        source = MediaSource.CAMERA.ordinal,
        messagingApp = null,
        messagingBucket = null,
        messagingSent = false,
        messagingHidden = false,
        isFavorite = false,
        inDownloads = false,
        generation = 1,
    )
}
