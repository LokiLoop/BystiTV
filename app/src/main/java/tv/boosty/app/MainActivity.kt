package tv.boosty.app

import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelProvider
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.pm.PackageManager
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import android.webkit.CookieManager
import org.json.JSONArray
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity() {
    private val settingsViewModel by lazy { ViewModelProvider(this)[SettingsViewModel::class.java] }
    private lateinit var composeRoot: ComposeView
    private var wifiStatusText by mutableStateOf("Wi-Fi")
    private var sessionSaved by mutableStateOf(false)
    private var accountNameText by mutableStateOf(BystiStrings.tr("Вход сохранён на устройстве", "Signed in on this device"))
    private var dashboardInfoText by mutableStateOf("")
    private var homeVideos by mutableStateOf<List<BoostyApiClient.Video>>(emptyList())
    private var homeCreators by mutableStateOf<List<BoostyApiClient.Creator>>(emptyList())
    private var homeLoading by mutableStateOf(false)
    private var homeMessage by mutableStateOf<String?>(null)
    private var restoreQueue by mutableStateOf<LibraryQueueSnapshot?>(null)
    private var availableUpdate by mutableStateOf<AvailableUpdate?>(null)
    private var updateDownloading by mutableStateOf(false)
    private var updateProgress by mutableStateOf(0)
    private var updateError by mutableStateOf<String?>(null)
    private var accentColorInt by mutableStateOf(android.graphics.Color.rgb(255, 92, 0))
    private val dashboardIo = Executors.newSingleThreadExecutor()
    private val tagsPrefetchIo = Executors.newSingleThreadExecutor()
    private val tagsPrefetchStarted = AtomicBoolean(false)
    private var refreshInProgress = false
    private var sessionVerified by mutableStateOf(false)
    private val handler = Handler(Looper.getMainLooper())
    private val wifiRefresh = object : Runnable {
        override fun run() {
            updateWifiStatus()
            handler.postDelayed(this, WIFI_REFRESH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        composeRoot = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        }
        setContentView(composeRoot)
        composeRoot.setContent {
            val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
            LaunchedEffect(settingsState.accentColor, settingsState.backgroundStyle, settingsState.backgroundOverlay) {
                val accent = settingsViewModel.accentColor(android.graphics.Color.rgb(255, 92, 0))
                accentColorInt = accent
                applyBackground(accent)
            }
            BystiTheme {
                BystiHomeScreen(
                    state = BystiHomeState(
                        accountName = accountNameText,
                        videos = homeVideos,
                        creators = homeCreators,
                        isLoading = homeLoading,
                        sessionSaved = sessionSaved,
                        message = homeMessage ?: dashboardInfoText.takeIf { it.isNotBlank() }
                    ),
                    onHome = { onHomePressed() },
                    onCatalog = { openCatalog("video") },
                    onSubscriptions = { openCatalog("subscriptions") },
                    onLive = { openCatalog("live") },
                    onSearch = { startActivity(Intent(this@MainActivity, CreatorSearchActivity::class.java)) },
                    onHistory = { openCatalog("history") },
                    onSettings = { showSettingsMenu() },
                    onPlay = { video, queue ->
                        val resume = WatchProgressRepository.get(this@MainActivity).get(video.id)?.positionMs ?: 0L
                        VideoLaunch.play(this@MainActivity, video, resume, queue)
                    },
                    onOpenAuthor = { video ->
                        openCreator(video.blogUrl, video.creator, null, null)
                    },
                    onOpenCreator = { creator ->
                        openCreator(creator.blogUrl, creator.name, creator.avatar, creator.description)
                    },
                    onSignIn = { onHomePressed() },
                    onPhoneLogin = {
                        startActivity(Intent(this@MainActivity, BystiPhoneLoginActivity::class.java))
                    },
                    onPairPhone = {
                        startActivity(Intent(this@MainActivity, BystiPairingActivity::class.java))
                    }
                )
                val pending = restoreQueue
                if (pending != null) {
                    SettingsChoiceDialog(
                        state = SettingsChoiceDialogState(
                            title = BystiStrings.tr("Продолжить просмотр?", "Continue watching?"),
                            options = listOf(BystiStrings.tr("Продолжить очередь", "Resume queue"), BystiStrings.tr("Открыть главную", "Open Home")),
                            dismissLabel = BystiStrings.tr("Закрыть", "Close"),
                            onSelected = { which ->
                                if (which == 0) {
                                    pending.items.getOrNull(pending.index)?.let { video ->
                                        VideoLaunch.play(this@MainActivity, video, pending.positionMs, pending.items)
                                    }
                                }
                                PersonalLibraryRepository.get(applicationContext).setPlaybackActive(false)
                                restoreQueue = null
                            }
                        ),
                        accent = BystiColors.Accent,
                        onDismiss = {
                            PersonalLibraryRepository.get(applicationContext).setPlaybackActive(false)
                            restoreQueue = null
                        }
                    )
                }
                availableUpdate?.let { update ->
                    AlertDialog(
                        onDismissRequest = {
                            if (!updateDownloading) dismissUpdate(update)
                        },
                        title = { Text(BystiStrings.tr("Доступно обновление ${update.version}", "Update ${update.version} available")) },
                        text = {
                            Column {
                                Text(
                                    BystiStrings.tr(
                                        "Текущая версия: ${BuildConfig.VERSION_NAME}. Новая версия уже опубликована в GitHub Releases.",
                                        "Current version: ${BuildConfig.VERSION_NAME}. A new version is published in GitHub Releases."
                                    )
                                )
                                when {
                                    updateDownloading -> {
                                        Spacer(Modifier.height(12.dp))
                                        LinearProgressIndicator(
                                            progress = { updateProgress.coerceIn(0, 100) / 100f },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(BystiStrings.tr("Загрузка… ${updateProgress}%", "Downloading… ${updateProgress}%"))
                                    }
                                    updateError != null -> {
                                        Spacer(Modifier.height(10.dp))
                                        Text(updateError.orEmpty())
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !updateDownloading,
                                onClick = {
                                    if (update.downloadUrl.isNullOrBlank()) {
                                        openUpdatePage(update)
                                    } else {
                                        downloadAndInstallUpdate(update)
                                    }
                                }
                            ) {
                                Text(BystiStrings.tr("Скачать и обновить", "Download and update"))
                            }
                        },
                        dismissButton = {
                            TextButton(
                                enabled = !updateDownloading,
                                onClick = { dismissUpdate(update) }
                            ) { Text(BystiStrings.tr("Позже", "Later")) }
                        }
                    )
                }
            }
        }
        if (savedInstanceState == null) maybeOfferPlaybackRestore()
        refreshAccountState()
        prefetchTagsOnce()
        applySavedTheme()
        updateWifiStatus()
        handleIntentExtras(intent)
        maybeCheckForUpdates()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentExtras(intent)
    }

    private fun handleIntentExtras(source: Intent?) {
        if (source?.getBooleanExtra(EXTRA_OPEN_SETTINGS, false) == true) {
            source.removeExtra(EXTRA_OPEN_SETTINGS)
            handler.post { showSettingsMenu() }
        }
    }

    private fun maybeCheckForUpdates() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        if (now - last < 30 * 60 * 1_000L) return
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, now).apply()
        lifecycleScope.launch {
            UpdateChecker.check(BuildConfig.VERSION_NAME).onSuccess { update ->
                if (update != null) {
                    val dismissed = prefs.getString(KEY_DISMISSED_UPDATE, null)
                    if (dismissed != update.version) availableUpdate = update
                }
            }
        }
    }

    private fun dismissUpdate(update: AvailableUpdate) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_DISMISSED_UPDATE, update.version)
            .apply()
        availableUpdate = null
        updateError = null
    }

    private fun openUpdatePage(update: AvailableUpdate) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(update.url))) }
        availableUpdate = null
    }

    private fun downloadAndInstallUpdate(update: AvailableUpdate) {
        if (updateDownloading) return
        updateDownloading = true
        updateProgress = 0
        updateError = null
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) { downloadUpdateApk(update) }
            updateDownloading = false
            if (file == null) {
                updateError = BystiStrings.tr(
                    "Не удалось скачать APK. Откройте страницу релиза и скачайте вручную.",
                    "Could not download the APK. Open the release page and download it manually."
                )
            } else {
                writeDiagnostic("update-downloaded version=${update.version} size=${file.length()}")
                availableUpdate = null
                if (!installUpdateApk(file)) {
                    updateError = BystiStrings.tr(
                        "APK загружен, но установщик не открылся. Разрешите установку из неизвестных источников.",
                        "APK downloaded, but the installer did not open. Allow installs from unknown sources."
                    )
                }
            }
        }
    }

    private fun downloadUpdateApk(update: AvailableUpdate): File? = runCatching {
        val url = update.downloadUrl ?: return null
        val dir = File(cacheDir, "updates").apply { mkdirs() }
        val file = File(dir, "update.apk")
        if (file.exists()) file.delete()
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "BYSTI-TV/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (connection.responseCode !in 200..299) return null
            val length = connection.contentLength.toLong()
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        total += read
                        if (length > 0) {
                            val percent = ((total * 100) / length).toInt().coerceIn(0, 100)
                            runOnUiThread { updateProgress = percent }
                        }
                    }
                }
            }
            if (file.length() <= 0L) return null
            val info = packageManager.getPackageArchiveInfo(file.absolutePath, 0) ?: return null
            if (info.packageName != packageName) return null
            file
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun installUpdateApk(file: File): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(this, "$packageName.updates", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        true
    }.getOrDefault(false)

    private fun writeDiagnostic(line: String) {
        runCatching {
            File(cacheDir, "playback_diagnostics.log").appendText(
                "${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())} $line\n"
            )
        }
    }

    private fun maybeOfferPlaybackRestore() {
        val library = PersonalLibraryRepository.get(applicationContext)
        if (!library.wasPlaybackActive()) return
        val queue = library.queue()
        if (queue == null) {
            library.setPlaybackActive(false)
            return
        }
        restoreQueue = queue
    }

    override fun onResume() {
        super.onResume()
        refreshAccountState()
        prefetchTagsOnce()
        val saved = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_SESSION_SAVED, false)
        if (saved && !refreshInProgress) refreshDashboard()
        handler.removeCallbacks(wifiRefresh)
        handler.post(wifiRefresh)
        maybeCheckForUpdates()
    }

    override fun onPause() {
        handler.removeCallbacks(wifiRefresh)
        super.onPause()
    }

    private fun refreshAccountState() {
        val saved = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_SESSION_SAVED, false)
        if (!saved) sessionVerified = false
        sessionSaved = saved
        if (!saved) {
            dashboardInfoText = ""
            homeVideos = emptyList()
            homeCreators = emptyList()
            homeLoading = false
            homeMessage = null
        }
        else if (!sessionVerified && !refreshInProgress) dashboardInfoText = BystiStrings.tr("Проверяем сохранённый вход…", "Checking saved sign-in…")
    }

    private fun onHomePressed() {
        val saved = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_SESSION_SAVED, false)
        if (saved) refreshDashboard()
    }

    /** Revalidates the WebView cookie jar / encrypted refresh-token session and reloads the home summary. */
    private fun refreshDashboard() {
        if (refreshInProgress) return
        val saved = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_SESSION_SAVED, false)
        if (!saved) return
        refreshInProgress = true
        homeLoading = true
        homeMessage = null
        dashboardInfoText = BystiStrings.tr("Проверяем вход и обновляем данные Boosty…", "Checking sign-in and refreshing Boosty…")
        runCatching { CookieManager.getInstance().flush() }
        val cookieHeader = runCatching { CookieManager.getInstance().getCookie("https://boosty.to").orEmpty() }.getOrDefault("")
        dashboardIo.execute {
            val api = BoostyApiClient(this)
            try {
                // A paired phone session must not be overwritten by stale WebView cookies.
                if (!api.hasSession() && cookieHeader.split(';').any { it.trim().startsWith("auth=") }) {
                    runCatching { api.importCookies(cookieHeader) }
                }
                val userResponse = api.currentUser()
                val profile = userResponse.optJSONObject("data") ?: userResponse
                val user = profile.optJSONObject("user") ?: profile
                val displayName = listOf("name", "username", "blogUrl").map { user.optString(it) }
                    .firstOrNull { it.isNotBlank() } ?: BystiStrings.tr("Аккаунт Boosty", "Boosty account")
                val subscriptions = api.subscriptions()
                val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
                val accountKey = FavoriteCreatorsRepository.canonicalCreatorId(
                    user.optString("blogUrl").ifBlank { displayName }
                ).ifBlank { displayName.lowercase() }
                prefs.edit()
                    .putString("account_display_name", displayName)
                    .putString("account_key", accountKey)
                    .apply()
                WatchProgressRepository.get(applicationContext).refreshAccount()
                var selectedBlog = prefs.getString("last_creator_blog", null)
                    ?.takeIf { it.isNotBlank() }
                    ?: prefs.getString("active_video_creator_blog", null)?.takeIf { it.isNotBlank() }
                if (selectedBlog.isNullOrBlank()) {
                    val firstCreator = subscriptions.firstOrNull()
                    selectedBlog = firstCreator?.blogUrl
                    if (!selectedBlog.isNullOrBlank()) {
                        prefs.edit().putString("last_creator_blog", selectedBlog)
                            .putString("last_creator_name", firstCreator?.name).apply()
                    }
                }
                val authorBlog = selectedBlog?.takeIf { it.isNotBlank() }
                val authorFeed = if (authorBlog != null) {
                    runCatching { api.postsPage(authorBlog, limit = 3) }.getOrNull()
                } else null
                val feedVideos = runCatching { api.feedPage().items }.getOrNull()
                runOnUiThread {
                    refreshInProgress = false
                    homeLoading = false
                    homeVideos = feedVideos.orEmpty()
                    homeCreators = subscriptions
                    homeMessage = if (feedVideos == null) BystiStrings.tr("Не удалось загрузить ленту. Проверьте сеть.", "Could not load the feed. Check your network.") else null
                    sessionVerified = true
                    sessionSaved = true
                    accountNameText = BystiStrings.tr("Вход сохранён · ${displayName}", "Signed in · ${displayName}")
                    dashboardInfoText = if (authorBlog == null)
                        BystiStrings.tr("Выберите автора в разделе «Подписки», чтобы увидеть его ленту.", "Choose an author in Subscriptions to see their feed.")
                    else ""
                }
            } catch (error: Exception) {
                val message = error.message ?: BystiStrings.tr("Неизвестная ошибка", "Unknown error")
                val expired = message.contains("session expired", ignoreCase = true) || message.contains("401")
                if (expired) api.clearSession()
                runOnUiThread {
                    refreshInProgress = false
                    homeLoading = false
                    homeMessage = message
                    if (expired) {
                        sessionVerified = false
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_SESSION_SAVED, false).apply()
                        sessionSaved = false
                        dashboardInfoText = BystiStrings.tr("Сессия Boosty истекла. Войдите снова, чтобы обновить главную.", "Boosty session expired. Sign in again to refresh Home.")
                    } else {
                        dashboardInfoText = if (sessionVerified)
                            BystiStrings.tr("Не удалось обновить данные. Проверьте сеть и нажмите «Главное» ещё раз.", "Could not refresh. Check your network and try Home again.")
                        else BystiStrings.tr("Не удалось проверить вход. Проверьте подключение и повторите обновление.", "Could not verify sign-in. Check your connection and refresh again.")
                    }
                }
            }
        }
    }

    private fun prefetchTagsOnce() {
        if (!tagsPrefetchStarted.compareAndSet(false, true)) return
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_SESSION_SAVED, false)) return
        val blog = prefs.getString("last_creator_blog", null) ?: return
        if (prefs.getString("tags_cache_blog", null) == blog && prefs.getString("tags_cache_json", null) != null) return
        tagsPrefetchIo.execute {
            runCatching {
                val tags = BoostyApiClient(this).blogTags(blog)
                val array = JSONArray()
                tags.forEach { tag -> array.put(org.json.JSONObject().put("id", tag.id).put("title", tag.title)) }
                prefs.edit().putString("tags_cache_blog", blog)
                    .putString("tags_cache_json", array.toString())
                    .putLong("tags_cache_time", System.currentTimeMillis()).apply()
            }
        }
    }

    override fun onDestroy() {
        dashboardIo.shutdownNow()
        tagsPrefetchIo.shutdownNow()
        handler.removeCallbacks(wifiRefresh)
        super.onDestroy()
    }

    private fun openCreator(
        blogUrl: String,
        name: String,
        avatar: String?,
        description: String?
    ) {
        val intent = Intent(this, CreatorFeedActivity::class.java)
            .putExtra(CatalogContract.EXTRA_CREATOR_BLOG, blogUrl)
            .putExtra(CatalogContract.EXTRA_CREATOR_NAME, name)
        if (!avatar.isNullOrBlank()) intent.putExtra(CreatorFeedActivity.EXTRA_CREATOR_AVATAR, avatar)
        if (!description.isNullOrBlank()) intent.putExtra(CreatorFeedActivity.EXTRA_CREATOR_DESCRIPTION, description)
        startActivity(intent)
    }

    private fun openCatalog(mode: String) {
        val target = when (mode) {
            "video" -> BystiCatalogActivity::class.java
            "subscriptions" -> ComposeSubscriptionsActivity::class.java
            "history" -> ComposeHistoryActivity::class.java
            "tags" -> ComposeTagsActivity::class.java
            "live" -> ComposeLiveActivity::class.java
            else -> ComposeCatalogActivity::class.java
        }
        val catalogIntent = Intent(this, target).putExtra(CatalogContract.EXTRA_MODE, mode)
        startActivity(catalogIntent)
    }

    private fun showSettingsMenu() {
        startActivity(Intent(this, BystiSettingsActivity::class.java))
    }

    private fun applyBackground(accent: Int) {
        val style = settingsViewModel.backgroundStyle()
        if (::composeRoot.isInitialized) {
            composeRoot.background = BoostyBackgroundDrawable(this, style, accent)
        }
    }

    private fun applySavedTheme() {
        val color = settingsViewModel.accentColor(android.graphics.Color.rgb(255, 92, 0))
        accentColorInt = color
        applyBackground(color)
    }



    @Suppress("DEPRECATION")
    private fun updateWifiStatus() {
        val connectivity = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivity.activeNetwork
        val capabilities = network?.let { connectivity.getNetworkCapabilities(it) }
        if (capabilities == null || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            wifiStatusText = "Нет сети"
            return
        }
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
            val level = WifiManager.calculateSignalLevel(wifi.connectionInfo.rssi, 4).coerceIn(0, 3)
            wifiStatusText = "Wi-Fi  " + "●".repeat(level + 1) + "○".repeat(3 - level)
        } else {
            wifiStatusText = "Сеть подключена"
        }
    }

    companion object {
        const val PREFS = "boosty_tv_preferences"
        const val KEY_SESSION_SAVED = "session_saved"
        const val EXTRA_SECTION = "tv.boosty.app.extra.SECTION"
        const val EXTRA_OPEN_SETTINGS = "tv.boosty.app.extra.OPEN_SETTINGS"
        private const val WIFI_REFRESH_MS = 10_000L
        private const val KEY_LAST_UPDATE_CHECK = "last_update_check_ms"
        private const val KEY_DISMISSED_UPDATE = "dismissed_update_version"
    }
}