package tv.boosty.app

/**
 * Serializes refresh-token rotation and skips stale refresh attempts.
 *
 * Multiple requests can receive 401 with the same access token. Only the first request
 * should rotate the refresh token; later requests must reuse the newly persisted session.
 */
internal class TokenRefreshCoordinator<T> {
    private val lock = Any()

    fun refreshIfUnchanged(
        staleAccessToken: String,
        loadCurrentSession: () -> Pair<String, T>,
        refresh: (T) -> Unit
    ): Boolean = synchronized(lock) {
        val (currentAccessToken, currentSession) = loadCurrentSession()
        if (currentAccessToken != staleAccessToken) {
            false
        } else {
            refresh(currentSession)
            true
        }
    }
}
