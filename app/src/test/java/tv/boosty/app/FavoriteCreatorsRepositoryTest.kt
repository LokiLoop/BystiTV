package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteCreatorsRepositoryTest {
    @Test
    fun mergesSubscriptionAndPinWithoutDuplicateAndHidesPinLabel() {
        val store = InMemoryPinnedCreators()
        val repository = FavoriteCreatorsRepository(store)
        repository.pin(creator("author-one"), pinnedAt = 100L)

        val merged = repository.mergeSubscriptions(listOf(creator("https://boosty.to/author-one")))

        assertEquals(1, merged.size)
        assertTrue(merged.single().isSubscribed)
        assertTrue(merged.single().isPinned)
        assertTrue(merged.single().isFavorite)
        assertFalse(merged.single().showPinnedLabel)
        assertFalse(merged.single().canUnpin)
        assertEquals(100L, merged.single().pinnedAt)
    }

    @Test
    fun pinnedCreatorReturnsToPinnedStateAfterSubscriptionEnds() {
        val repository = FavoriteCreatorsRepository(InMemoryPinnedCreators())
        repository.pin(creator("author-one"), pinnedAt = 100L)
        repository.mergeSubscriptions(listOf(creator("author-one")))

        val afterUnsubscribe = repository.mergeSubscriptions(emptyList())

        assertEquals(1, afterUnsubscribe.size)
        assertFalse(afterUnsubscribe.single().isSubscribed)
        assertTrue(afterUnsubscribe.single().isPinned)
        assertTrue(afterUnsubscribe.single().showPinnedLabel)
        assertTrue(afterUnsubscribe.single().canUnpin)
    }

    @Test
    fun cannotUnpinCreatorThatIsCurrentlySubscribed() {
        val repository = FavoriteCreatorsRepository(InMemoryPinnedCreators())
        repository.pin(creator("author-one"))

        assertFalse(repository.unpin("author-one", listOf(creator("author-one"))))
        assertEquals(1, repository.pinnedCreators().size)
    }

    @Test
    fun unpinRemovesOnlyLocalFavorite() {
        val repository = FavoriteCreatorsRepository(InMemoryPinnedCreators())
        repository.pin(creator("author-one"))

        assertTrue(repository.unpin("author-one", emptyList()))
        assertTrue(repository.mergeSubscriptions(emptyList()).isEmpty())
    }

    @Test
    fun identityUsesCanonicalBlogSlugNotDisplayName() {
        assertEquals(
            "author-one",
            FavoriteCreatorsRepository.canonicalCreatorId("https://boosty.to/author-one/")
        )
    }

    private fun creator(blog: String) =
        BoostyApiClient.Creator(blog, "Author One", null, "Description")
}

private class InMemoryPinnedCreators : PinnedCreatorsDataSource {
    private var stored = emptyList<FavoriteCreator>()
    override fun readAll(): List<FavoriteCreator> = stored.toList()
    override fun writeAll(creators: List<FavoriteCreator>) {
        stored = creators.toList()
    }
}
