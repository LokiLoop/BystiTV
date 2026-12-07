package tv.boosty.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BystiPairingPageTest {
    @Test
    fun rendersBookmarkletAndTargetWithoutLeftoverTokens() {
        val html = BystiPairingPage.html(
            key = "test-key",
            targetPath = "/p/test-key",
            baseUrl = "http://192.168.0.10:8080"
        )

        assertTrue(html.contains("/p/test-key"))
        assertTrue(html.contains("javascript:"))
        assertFalse(html.contains("__BOOKMARKLET__"))
        assertFalse(html.contains("__TARGET__"))
        assertFalse(html.contains("__PAGE_SCRIPT__"))
        assertFalse(html.contains("__KEY__"))
    }
}
