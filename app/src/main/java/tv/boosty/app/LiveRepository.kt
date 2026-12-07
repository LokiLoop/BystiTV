package tv.boosty.app

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class CreatorLiveInfo(
    val creator: BoostyApiClient.Creator,
    val status: BoostyApiClient.LiveStatus
)

interface LiveRepository {
    fun hasSession(): Boolean
    suspend fun loadLiveCreators(): List<CreatorLiveInfo>
}

class DefaultLiveRepository(
    private val api: BoostyApiClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxConcurrentChecks: Int = 4
) : LiveRepository {
    override fun hasSession(): Boolean = api.hasSession()

    override suspend fun loadLiveCreators(): List<CreatorLiveInfo> = withContext(ioDispatcher) {
        val creators = api.subscriptions()
        if (creators.isEmpty()) return@withContext emptyList()
        val semaphore = Semaphore(maxConcurrentChecks.coerceAtLeast(1))
        coroutineScope {
            creators.map { creator ->
                async {
                    semaphore.withPermit {
                        val status = runCatching { api.liveStatus(creator.blogUrl) }
                            .getOrElse { BoostyApiClient.LiveStatus(false, "", null, null) }
                        CreatorLiveInfo(creator, status)
                    }
                }
            }.awaitAll().sortedByDescending { it.status.isLive }
        }
    }
}
