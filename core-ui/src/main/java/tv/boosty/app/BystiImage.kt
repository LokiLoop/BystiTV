package tv.boosty.app

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.URL

private object CatalogImageMemoryCache {
    private const val MAX_DISK_CACHE_BYTES = 32L * 1024L * 1024L
    private val cache = object : LruCache<String, android.graphics.Bitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }
    private val inFlight = HashMap<String, java.util.concurrent.FutureTask<android.graphics.Bitmap?>>()
    private val ioExecutor = java.util.concurrent.Executors.newFixedThreadPool(2)
    private var writesSincePrune = 0

    fun get(key: String): android.graphics.Bitmap? = cache.get(key)

    private fun put(key: String, bitmap: android.graphics.Bitmap) {
        cache.put(key, bitmap)
    }

    /**
     * Loads a bitmap once per URL+size. Both the backdrop and the fitted
     * foreground in [BystiArtwork] share the same in-flight task.
     */
    fun load(
        context: android.content.Context,
        key: String,
        url: String,
        maxWidth: Int,
        maxHeight: Int
    ): android.graphics.Bitmap? {
        val task: java.util.concurrent.FutureTask<android.graphics.Bitmap?>
        synchronized(this) {
            cache.get(key)?.let { return it }
            val existing = inFlight[key]
            if (existing != null) {
                task = existing
            } else {
                task = java.util.concurrent.FutureTask {
                    try {
                        decodeCached(context.applicationContext, key, url, maxWidth, maxHeight)
                            ?.also { put(key, it) }
                    } finally {
                        synchronized(this) { inFlight.remove(key) }
                    }
                }
                inFlight[key] = task
                ioExecutor.execute(task)
            }
        }
        return runCatching { task.get() }.getOrNull()
    }

    private fun decodeCached(
        context: android.content.Context,
        key: String,
        url: String,
        maxWidth: Int,
        maxHeight: Int
    ): android.graphics.Bitmap? {
        val file = posterFile(context, key)
        if (file.exists()) {
            val cachedBytes = runCatching { file.readBytes() }.getOrNull()
            if (cachedBytes != null && cachedBytes.isNotEmpty()) {
                decodeBytes(cachedBytes, maxWidth, maxHeight)?.let { return it }
            }
            runCatching { file.delete() }
        }
        val bytes = download(url) ?: return null
        if (bytes.isNotEmpty()) {
            runCatching {
                file.parentFile?.mkdirs()
                file.writeBytes(bytes)
                writesSincePrune += 1
                if (writesSincePrune >= 8) {
                    writesSincePrune = 0
                    prunePosters(context)
                }
            }
        }
        return decodeBytes(bytes, maxWidth, maxHeight)
    }

    private fun posterFile(context: android.content.Context, key: String): java.io.File {
        val dir = java.io.File(context.filesDir, "poster_cache").apply { mkdirs() }
        return java.io.File(dir, Integer.toHexString(key.hashCode()) + ".img")
    }

    private fun prunePosters(context: android.content.Context) {
        val dir = java.io.File(context.filesDir, "poster_cache")
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= MAX_DISK_CACHE_BYTES) break
            total -= file.length()
            runCatching { file.delete() }
        }
    }

    private fun download(url: String): ByteArray? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 6000
        connection.readTimeout = 10000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "image/*")
        try {
            BufferedInputStream(connection.inputStream, 64 * 1024).use { stream ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(64 * 1024)
                var total = 0
                while (true) {
                    val read = stream.read(chunk)
                    if (read < 0) break
                    total += read
                    if (total > 12 * 1024 * 1024) break
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun decodeBytes(
        bytes: ByteArray,
        maxWidth: Int,
        maxHeight: Int
    ): android.graphics.Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxWidth || bounds.outHeight / sample > maxHeight) {
            sample *= 2
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
            inDither = true
        })
    }

    private fun decode(url: String, maxWidth: Int, maxHeight: Int): android.graphics.Bitmap? {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 6000
        connection.readTimeout = 10000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "image/*")
        try {
            val bytes = BufferedInputStream(connection.inputStream, 64 * 1024).use { stream ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(64 * 1024)
                var total = 0
                while (true) {
                    val read = stream.read(chunk)
                    if (read < 0) break
                    total += read
                    if (total > 12 * 1024 * 1024) break
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > maxWidth || bounds.outHeight / sample > maxHeight) {
                sample *= 2
            }
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                inDither = true
            })
        } finally {
            connection.disconnect()
        }
    }
}

@Composable
fun CatalogImage(
    url: String?,
    modifier: Modifier = Modifier,
    scale: ContentScale = ContentScale.Crop,
    maxWidth: Int = 640,
    maxHeight: Int = 360
) {
    val context = LocalContext.current
    val cacheKey = "$url#${maxWidth}x$maxHeight"
    var bitmap by remember(cacheKey) {
        mutableStateOf(url?.takeIf { it.startsWith("https://") }?.let { CatalogImageMemoryCache.get(cacheKey) })
    }
    LaunchedEffect(cacheKey) {
        if (!url.isNullOrBlank() && url.startsWith("https://") && bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                CatalogImageMemoryCache.load(context.applicationContext, cacheKey, url, maxWidth, maxHeight)
            }
            if (loaded != null) bitmap = loaded
        }
    }
    if (bitmap != null) {
        Image(bitmap!!.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = scale)
    } else {
        // Transparent placeholder: the parent card/surface shows through while loading.
        Box(modifier)
    }
}

