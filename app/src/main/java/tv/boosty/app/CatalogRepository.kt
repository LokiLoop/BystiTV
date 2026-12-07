package tv.boosty.app

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Data boundary for the video catalog.
 *
 * BoostyApiClient remains the existing source of truth; the repository owns
 * dispatcher selection so UI code never runs its blocking HTTP methods.
 */
interface CatalogRepository {
    fun hasSession(): Boolean

    suspend fun loadFeed(offset: String?): BoostyApiClient.PostPage

    suspend fun loadSubscriptions(): List<BoostyApiClient.Creator> = emptyList()

    suspend fun searchCreators(query: String, offset: String?): CreatorSearchPage =
        CreatorSearchPage(emptyList(), null, false)

    suspend fun loadCreatorFeed(blog: String, offset: String?): BoostyApiClient.PostPage =
        loadFeed(offset)

    suspend fun loadCreatorPosts(blog: String, offset: String?): CreatorPostPage =
        throw UnsupportedOperationException("Смешанная лента автора не поддерживается этим repository")

    suspend fun loadComments(blog: String, postId: String, offset: Long?): BoostyCommentsPage =
        throw UnsupportedOperationException("Комментарии не поддерживаются этим repository")

    suspend fun sendComment(blog: String, postId: String, text: String): BoostyComment =
        throw UnsupportedOperationException("Отправка комментариев не поддерживается этим repository")

    suspend fun loadSubscriptionLevels(blog: String): List<CreatorSubscriptionLevel> =
        throw UnsupportedOperationException("Уровни подписки не поддерживаются этим repository")

    suspend fun loadTaggedCreatorFeed(blog: String, tagId: String, offset: String?): BoostyApiClient.PostPage =
        loadCreatorFeed(blog, offset)
}

class DefaultCatalogRepository(
    private val apiClient: BoostyApiClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : CatalogRepository {
    override fun hasSession(): Boolean = apiClient.hasSession()

    override suspend fun loadFeed(offset: String?): BoostyApiClient.PostPage =
        withContext(ioDispatcher) {
            apiClient.feedPage(offset)
        }

    override suspend fun loadSubscriptions(): List<BoostyApiClient.Creator> =
        withContext(ioDispatcher) {
            apiClient.subscriptions()
        }

    override suspend fun searchCreators(query: String, offset: String?): CreatorSearchPage =
        withContext(ioDispatcher) {
            apiClient.searchCreators(query, offset)
        }

    override suspend fun loadCreatorFeed(blog: String, offset: String?): BoostyApiClient.PostPage =
        withContext(ioDispatcher) {
            apiClient.authorVideoPage(blog, offset = offset)
        }

    override suspend fun loadCreatorPosts(blog: String, offset: String?): CreatorPostPage =
        withContext(ioDispatcher) {
            apiClient.creatorPostsPage(blog, offset)
        }

    override suspend fun loadComments(blog: String, postId: String, offset: Long?): BoostyCommentsPage =
        withContext(ioDispatcher) { apiClient.commentsPage(blog, postId, offset) }

    override suspend fun sendComment(blog: String, postId: String, text: String): BoostyComment =
        withContext(ioDispatcher) { apiClient.createComment(blog, postId, text) }

    override suspend fun loadSubscriptionLevels(blog: String): List<CreatorSubscriptionLevel> =
        withContext(ioDispatcher) {
            apiClient.subscriptionLevels(blog)
        }

    override suspend fun loadTaggedCreatorFeed(blog: String, tagId: String, offset: String?): BoostyApiClient.PostPage =
        withContext(ioDispatcher) {
            apiClient.authorVideoPage(blog, tagId, offset)
        }
}
