package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalLibraryRepositoryTest {
    @Test
    fun togglesWatchLaterAndFavourites() {
        val repository = repository("alice")

        assertTrue(repository.toggleWatchLater(video("v1")))
        assertTrue(repository.isWatchLater(mediaId("v1")))
        assertFalse(repository.toggleWatchLater(video("v1")))
        assertFalse(repository.isWatchLater(mediaId("v1")))

        assertTrue(repository.toggleFavorite(video("v2")))
        assertTrue(repository.isFavorite(mediaId("v2")))
        assertEquals(listOf(mediaId("v2")), repository.favorites().map { it.id })
    }

    @Test
    fun separatesLibrariesByAccount() {
        var account = "alice"
        val repository = repository { account }

        repository.toggleWatchLater(video("alice-video"))
        account = "bob"

        assertTrue(repository.watchLater().isEmpty())
        repository.toggleWatchLater(video("bob-video"))
        assertEquals(listOf(mediaId("bob-video")), repository.watchLater().map { it.id })

        account = "alice"
        assertEquals(listOf(mediaId("alice-video")), repository.watchLater().map { it.id })
    }

    @Test
    fun migratesDefaultAccountDataWhenAccountKeyAppears() {
        var account = "default"
        val prefs = InMemoryLibraryPrefs()
        val repository = PersonalLibraryRepository(prefs) { account }

        repository.toggleWatchLater(video("before-login"))
        account = "alice"

        assertEquals(listOf(mediaId("before-login")), repository.watchLater().map { it.id })
    }

    @Test
    fun storesQueueIndexAndPosition() {
        val repository = repository("alice")
        val queue = listOf(video("a"), video("b"), video("c"))

        repository.saveQueue(queue, mediaId("b"), positionMs = 12_000L)
        val snapshot = repository.queue() ?: error("queue missing")
        assertEquals(1, snapshot.index)
        assertEquals(12_000L, snapshot.positionMs)
        assertEquals(listOf(mediaId("a"), mediaId("b"), mediaId("c")), snapshot.items.map { it.id })

        repository.updateQueuePosition(mediaId("c"), 45_000L)
        val updated = repository.queue() ?: error("queue missing")
        assertEquals(2, updated.index)
        assertEquals(45_000L, updated.positionMs)
    }

    @Test
    fun queueSupportsRemoveMoveAndAppend() {
        val repository = repository("alice")
        repository.saveQueue(listOf(video("a"), video("b"), video("c")), mediaId("b"), 5_000L)

        repository.removeFromQueue(mediaId("a"))
        val afterRemove = repository.queue() ?: error("queue missing")
        assertEquals(listOf(mediaId("b"), mediaId("c")), afterRemove.items.map { it.id })
        assertEquals(0, afterRemove.index)
        assertEquals(5_000L, afterRemove.positionMs)

        repository.moveQueueItem(mediaId("c"), -1)
        val afterMove = repository.queue() ?: error("queue missing")
        assertEquals(listOf(mediaId("c"), mediaId("b")), afterMove.items.map { it.id })
        assertEquals(1, afterMove.index)

        repository.appendToQueue(video("d"))
        val afterAppend = repository.queue() ?: error("queue missing")
        assertEquals(listOf(mediaId("c"), mediaId("b"), mediaId("d")), afterAppend.items.map { it.id })
        assertEquals(1, afterAppend.index)
    }

    @Test
    fun removingCurrentQueueItemKeepsPlayableIndex() {
        val repository = repository("alice")
        repository.saveQueue(listOf(video("a"), video("b")), mediaId("b"), 9_000L)

        repository.removeFromQueue(mediaId("b"))
        val snapshot = repository.queue() ?: error("queue missing")
        assertEquals(listOf(mediaId("a")), snapshot.items.map { it.id })
        assertEquals(0, snapshot.index)
        assertEquals(0L, snapshot.positionMs)
    }

    @Test
    fun cachedSnapshotsStayConsistentAfterMutations() {
        val repository = repository("alice")

        // Prime every cache while the lists are still empty.
        assertTrue(repository.watchLater().isEmpty())
        assertTrue(repository.favorites().isEmpty())
        assertTrue(repository.marks().isEmpty())
        assertNull(repository.queue())

        repository.toggleWatchLater(video("v1"))
        repository.toggleFavorite(video("v2"))
        repository.setMarkedWatched(mediaId("v3"), true)
        repository.saveQueue(listOf(video("a"), video("b")), mediaId("a"), 7_000L)

        assertEquals(listOf(mediaId("v1")), repository.watchLater().map { it.id })
        assertEquals(listOf(mediaId("v2")), repository.favorites().map { it.id })
        assertTrue(repository.isMarkedWatched(mediaId("v3")))
        assertTrue(repository.isInQueue(mediaId("b")))

        repository.clearWatchLater()
        repository.clearFavorites()
        repository.clearQueue()
        repository.setMarkedWatched(mediaId("v3"), false)

        assertTrue(repository.watchLater().isEmpty())
        assertTrue(repository.favorites().isEmpty())
        assertFalse(repository.isMarkedWatched(mediaId("v3")))
        assertNull(repository.queue())
    }

    @Test
    fun storesLibrarySortPerAccount() {
        var account = "alice"
        val repository = repository { account }

        assertEquals("newest", repository.librarySort())
        repository.setLibrarySort("title")
        assertEquals("title", repository.librarySort())

        account = "bob"
        assertEquals("newest", repository.librarySort())
    }

    @Test
    fun storesMarksAndPlaybackFlag() {
        val repository = repository("alice")

        repository.setMarkedWatched(mediaId("v1"), true)
        assertTrue(repository.isMarkedWatched(mediaId("v1")))
        repository.setMarkedWatched(mediaId("v1"), false)
        assertFalse(repository.isMarkedWatched(mediaId("v1")))

        repository.setPlaybackActive(true)
        assertTrue(repository.wasPlaybackActive())
        repository.clearAll()
        assertFalse(repository.wasPlaybackActive())
        assertTrue(repository.marks().isEmpty())
    }

    @Test
    fun clearAllKeepsRepositoryUsable() {
        val repository = repository("alice")
        repository.toggleWatchLater(video("v1"))
        repository.toggleFavorite(video("v2"))
        repository.saveQueue(listOf(video("v1")), mediaId("v1"), 1_000L)

        repository.clearAll()

        assertTrue(repository.watchLater().isEmpty())
        assertTrue(repository.favorites().isEmpty())
        assertNull(repository.queue())
    }

    private fun repository(account: String): PersonalLibraryRepository =
        repository { account }

    private fun repository(accountProvider: () -> String): PersonalLibraryRepository =
        PersonalLibraryRepository(InMemoryLibraryPrefs(), accountProvider)

    private fun mediaId(raw: String): String = "author:post-$raw"

    private fun video(id: String): BoostyApiClient.Video = BoostyApiClient.Video(
        id = mediaId(id),
        postId = "post-$id",
        blogUrl = "author",
        creator = "Author",
        title = "Video $id",
        description = "",
        preview = null,
        streamUrl = "https://cdn.example/$id.mp4",
        date = 0L,
        duration = 60L,
        access = null
    )
}

private class InMemoryLibraryPrefs : LibraryPrefs {
    private val values = mutableMapOf<String, String>()

    override fun getString(key: String, defaultValue: String?): String? = values[key] ?: defaultValue

    override fun putString(key: String, value: String) {
        values[key] = value
    }

    override fun remove(key: String) {
        values.remove(key)
    }

    override fun contains(key: String): Boolean = values.containsKey(key)
}
