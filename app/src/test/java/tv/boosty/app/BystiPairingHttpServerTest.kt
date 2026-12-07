package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class BystiPairingHttpServerTest {
    @Test
    fun servesPageAndAcceptsUrlEncodedBody() {
        val server = BystiMiniHttpServer(0) { request ->
            if (request.method == "POST") {
                BystiHttpResponse.html("got ${request.formField("x")}")
            } else {
                BystiHttpResponse.html("ok")
            }
        }
        val port = server.start()
        try {
            assertEquals("ok", URL("http://127.0.0.1:$port/link").readText())

            val connection = URL("http://127.0.0.1:$port/pair").openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.outputStream.use { it.write("x=hello".toByteArray(Charsets.UTF_8)) }
            assertEquals(
                "got hello",
                connection.inputStream.bufferedReader().use { it.readText() }
            )
        } finally {
            server.stop()
        }
    }
}
