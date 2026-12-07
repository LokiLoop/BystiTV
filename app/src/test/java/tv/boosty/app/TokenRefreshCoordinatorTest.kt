package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class TokenRefreshCoordinatorTest {
    @Test
    fun refreshesWhenStoredAccessTokenStillMatchesTheRejectedToken() {
        val coordinator = TokenRefreshCoordinator<String>()
        var storedToken = "old-token"
        var refreshedSession: String? = null

        val refreshed = coordinator.refreshIfUnchanged(
            staleAccessToken = "old-token",
            loadCurrentSession = { storedToken to "current-session" },
            refresh = {
                refreshedSession = it
                storedToken = "new-token"
            }
        )

        assertTrue(refreshed)
        assertEquals("current-session", refreshedSession)
        assertEquals("new-token", storedToken)
    }

    @Test
    fun skipsRefreshWhenAnotherRequestAlreadyRotatedTheToken() {
        val coordinator = TokenRefreshCoordinator<String>()
        var refreshCount = 0

        val refreshed = coordinator.refreshIfUnchanged(
            staleAccessToken = "old-token",
            loadCurrentSession = { "new-token" to "latest-session" },
            refresh = { refreshCount++ }
        )

        assertFalse(refreshed)
        assertEquals(0, refreshCount)
    }

    @Test
    fun concurrentUnauthorizedRequestsRotateTheRefreshTokenOnlyOnce() {
        val coordinator = TokenRefreshCoordinator<String>()
        val storedToken = AtomicReference("old-token")
        val refreshCount = AtomicInteger()
        val ready = CountDownLatch(2)
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)

        try {
            val tasks = (1..2).map {
                executor.submit<Boolean> {
                    ready.countDown()
                    check(start.await(5, TimeUnit.SECONDS))
                    coordinator.refreshIfUnchanged(
                        staleAccessToken = "old-token",
                        loadCurrentSession = { storedToken.get() to "session" },
                        refresh = {
                            refreshCount.incrementAndGet()
                            storedToken.set("new-token")
                        }
                    )
                }
            }

            assertTrue(ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            val results = tasks.map { it.get(5, TimeUnit.SECONDS) }

            assertEquals(1, results.count { it })
            assertEquals(1, refreshCount.get())
            assertEquals("new-token", storedToken.get())
        } finally {
            executor.shutdownNow()
        }
    }
}
