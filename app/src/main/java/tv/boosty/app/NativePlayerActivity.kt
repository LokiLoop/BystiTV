@file:Suppress("UnsafeOptInUsageError")

package tv.boosty.app

import tv.boosty.player.VideoQuality
import tv.boosty.settings.SettingsRepository

import android.content.pm.ActivityInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.Uri
import android.os.Bundle
import android.app.PendingIntent
import android.content.Intent
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import tv.boosty.player.AdaptiveQuality
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Compose-first playback host.
 *
 * Media3 remains the playback engine; all player controls, overlays and settings
 * are rendered by ComposePlayerScreen. Intent extras remain compatible with
 * existing catalog, history and live entry points.
 */
class NativePlayerActivity : ComponentActivity() {
    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var activePlayer by mutableStateOf<ExoPlayer?>(null)
    private var activeTrackSelector by mutableStateOf<DefaultTrackSelector?>(null)
    private var playbackUri: Uri? = null
    private var lastPositionMs: Long = 0L
    private var lastDurationMs: Long = 0L
    private var lastSampledPositionMs: Long = 0L
    private var lastSeekTargetMs: Long? = null
    private var playedAfterSeekMs: Long = 0L
    private var mediaId: String? = null
    private var boostyVideoId: String? = null
    private var lastSyncedVideoId: String? = null
    private var lastSyncedSecond: Long = -1L
    private var playbackError by mutableStateOf<String?>(null)
    private var fallbackUrls: List<String> = emptyList()
    private var qualityVariants by mutableStateOf<List<Pair<String, String>>>(emptyList())
    private var streamRefreshAttempted = false
    private var selectedQualityUrl by mutableStateOf<String?>(null)
    private var pendingQualityUrl: String? = null
    private val bandwidthMeter by lazy(LazyThreadSafetyMode.NONE) {
        DefaultBandwidthMeter.Builder(this).build()
    }
    private var lowBandwidthSamples = 0
    private var lastAbrSwitchMs = 0L
    private var lastAbrCheckMs = 0L
    private var highBandwidthSamples = 0
    private val hlsRetriedUrls = mutableSetOf<String>()
    private val failedStreamUrls = mutableSetOf<String>()
    private var fallbackSequence = PlaybackFallbackSequence(emptyList())
    private var resumePromptPositionMs by mutableStateOf(0L)
    private var progressSaveJob: Job? = null
    private var playbackCompleted: Boolean = false
    private var playbackStarted: Boolean = false
    private var bufferingSinceMs: Long = 0L
    private var autoQualityDowngrades: Int = 0
    private var audioPreferenceApplied = false
    private var subtitlePreferenceApplied = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var pendingNetworkRecovery = false
    private var reconnectJob: Job? = null
    private var reconnecting by mutableStateOf(false)
    private var reconnectAttempts = 0
    private var wifiLock: WifiManager.WifiLock? = null
    private val watchProgressRepository by lazy(LazyThreadSafetyMode.NONE) { WatchProgressRepository.get(applicationContext) }
    private val playerPreferences by lazy(LazyThreadSafetyMode.NONE) {
        PlayerPreferences(this)
    }

    // Keep Android TV awake only while the native player Activity is visible.
    // This also covers paused playback, but releases the flag when the app leaves foreground.
    override fun onStart() {
        super.onStart()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        registerNetworkMonitor()
        acquireWifiLock()
    }

    override fun onStop() {
        reconnectJob?.cancel()
        reconnectJob = null
        releaseWifiLock()
        unregisterNetworkMonitor()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        savePosition()
        progressSaveJob?.cancel()
        progressSaveJob = null
        mediaSession?.release()
        mediaSession = null
        player?.release()
        player = null
        activePlayer = null
        activeTrackSelector = null
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY

        mediaId = intent.getStringExtra(EXTRA_MEDIA_ID)
            ?.takeIf { it.isNotBlank() && it.length <= 200 }
        boostyVideoId = intent.getStringExtra(EXTRA_VIDEO_ID)
            ?.takeIf { it.isNotBlank() && it.length <= 200 }
        PersonalLibraryRepository.get(applicationContext).setPlaybackActive(true)

        val rawUrl = intent.getStringExtra(EXTRA_STREAM_URL)
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull()
        playbackUri = uri?.takeIf { isAllowedMediaUri(it) }
        selectedQualityUrl = playbackUri?.toString()
        qualityVariants = intent.getStringArrayListExtra(EXTRA_QUALITY_URLS).orEmpty()
            .zip(intent.getStringArrayListExtra(EXTRA_QUALITY_LABELS).orEmpty())
            .filter { (url, label) -> isAllowedMediaUri(Uri.parse(url)) && label.isNotBlank() }
            .map { (url, label) -> VideoQuality.normalize(label) to url }
            .filter { (label, _) -> VideoQuality.isOffered(label) }
            .groupBy { it.first }
            .flatMap { (_, mirrors) ->
                // Best known CDN host first for each resolution; the UI still shows
                // only one row per resolution.
                StreamHostHealth.rank(mirrors.map { it.second }).mapNotNull { url ->
                    mirrors.firstOrNull { it.second == url }
                }
            }
        // Restore the last manually chosen rendition, like the reference player.
        val savedLabel = playerPreferences.load().qualityLabel?.let(VideoQuality::normalize)
        // Default priority is 1080p; fall back to the nearest available fixed
        // rendition, and only then to Auto. No preference is written, so ABR may
        // still lower the quality when the network cannot sustain 1080p.
        val preferredLabel = savedLabel ?: listOf("1080p", "720p", "480p", "360p", VideoQuality.AUTO)
            .firstOrNull { label -> qualityVariants.any { it.first == label } }
        qualityVariants.firstOrNull { it.first == preferredLabel }?.let { (_, url) ->
            val preferred = runCatching { Uri.parse(url) }.getOrNull()?.takeIf(::isAllowedMediaUri)
            if (preferred != null) {
                playbackUri = preferred
                selectedQualityUrl = url
            }
        }
        // Prefer the fastest known mirror for the initially selected quality.
        qualityVariants.firstOrNull { it.second == playbackUri?.toString() }?.first?.let { label ->
            val mirrors = qualityVariants.filter { it.first == label }.map { it.second }
            val best = StreamHostHealth.rank(mirrors).firstOrNull()
            if (best != null) {
                runCatching { Uri.parse(best) }.getOrNull()?.takeIf(::isAllowedMediaUri)?.let {
                    playbackUri = it
                    selectedQualityUrl = best
                }
            }
        }
        fallbackUrls = StreamHostHealth.rank(
            intent.getStringArrayListExtra(EXTRA_FALLBACK_URLS).orEmpty()
                .filter { candidate -> runCatching { Uri.parse(candidate) }.getOrNull()?.let(::isAllowedMediaUri) == true }
                .filter { it != playbackUri?.toString() }.distinct()
        )
        fallbackSequence = PlaybackFallbackSequence(listOfNotNull(playbackUri?.toString()) + fallbackUrls)
        if (playbackUri == null && (intent.getStringArrayListExtra(EXTRA_PLAYLIST_URLS).isNullOrEmpty())) {
            playbackError = BystiStrings.tr("Ссылка на видео отсутствует или имеет неподдерживаемый формат.", "Video link is missing or has an unsupported format.")
        }
        resumePromptPositionMs = savedPosition().takeIf { it >= MIN_RESUME_POSITION_MS } ?: 0L
        logPlaybackDiagnostic(
            "player-open media=${mediaId.orEmpty()} videoId=${boostyVideoId.orEmpty()} " +
                "variants=${qualityVariants.size} fallbacks=${fallbackUrls.size} " +
                "url=${playbackUri?.host.orEmpty()}"
        )
        startPlayback(playbackUri)
        resolveBoostyVideoId()

        val settings = SettingsRepository(this)
        val accent = settings.accentColor(android.graphics.Color.rgb(255, 92, 0))
        val backgroundOverlay = settings.backgroundOverlay() ?: "dark"
        setContent {
            val currentPlayer = activePlayer
            val currentSelector = activeTrackSelector
            if (currentPlayer != null && currentSelector != null) {
                ComposePlayerScreen(
                    player = currentPlayer,
                    trackSelector = currentSelector,
                    mediaTitle = intent.getStringExtra(EXTRA_MEDIA_TITLE).orEmpty().ifBlank { "Boosty" },
                    accentColor = accent,
                    backgroundOverlay = backgroundOverlay,
                    initialError = playbackError,
                    reconnecting = reconnecting,
                    resumePositionMs = resumePromptPositionMs,
                    qualityVariants = qualityVariants,
                    selectedQualityUrl = selectedQualityUrl,
                    authorKey = authorKey(),
                    onSelectQuality = { selectedUrl ->
                        qualityVariants.firstOrNull { it.second == selectedUrl }?.first?.let { label ->
                            playerPreferences.saveQuality(label)
                        }
                        val current = player
                        val unstable = !isNetworkOnline() ||
                            current?.playbackState == Player.STATE_BUFFERING
                        if (unstable) {
                            // Never destroy a working buffer while the network is
                            // down or the current stream is still rebuffering.
                            pendingQualityUrl = selectedUrl
                            android.widget.Toast.makeText(
                                this,
                                BystiStrings.tr(
                                    "Качество изменится, когда сеть и буфер восстановятся",
                                    "Quality will change when the network and buffer recover"
                                ),
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            pendingQualityUrl = null
                            autoQualityDowngrades = 0
                            switchQuality(selectedUrl)
                        }
                    },
                    onResumeDecision = { resume ->
                        val current = player
                        if (current != null) {
                            if (!resume) {
                                current.seekTo(0L)
                                lastPositionMs = 0L
                                clearSavedPosition()
                            }
                            current.play()
                        }
                        resumePromptPositionMs = 0L
                    },
                    onExit = { finish() },
                    onRetryPlayback = { restartPlayback() },
                    onBackToDescription = { finish() }
                )
            }
        }
    }

    private fun downgradeQualityOnBuffer() {
        bufferingSinceMs = 0L
        // Never override a manual quality choice; Auto means "let the player adapt".
        if (playerPreferences.load().qualityLabel != null) return
        if (autoQualityDowngrades >= 1 || qualityVariants.size < 2) return
        val currentUrl = playbackUri?.toString() ?: selectedQualityUrl ?: return
        val current = qualityVariants.firstOrNull { it.second == currentUrl }
        val currentHeight = current?.let { qualityHeight(it.first) }
        val lower = if (currentHeight != null) {
            qualityVariants
                .mapNotNull { (label, url) -> qualityHeight(label)?.let { it to url } }
                .filter { it.first < currentHeight }
                .maxByOrNull { it.first }
        } else {
            val index = qualityVariants.indexOfFirst { it.second == currentUrl }
            qualityVariants.getOrNull(index + 1)?.let { qualityHeight(it.first)?.let { h -> h to it.second } }
        }
        val target = lower?.second ?: return
        if (target == currentUrl) return
        autoQualityDowngrades += 1
        switchQuality(target)
    }

    private fun qualityHeight(label: String): Int? =
        Regex("(\\d{3,4})").find(label)?.groupValues?.getOrNull(1)?.toIntOrNull()

    private fun switchQuality(url: String) {
        pendingQualityUrl = null
        val uri = runCatching { Uri.parse(url) }.getOrNull()?.takeIf(::isAllowedMediaUri) ?: return
        if (uri == playbackUri) return
        val current = player
        if (current == null || current.mediaItemCount == 0) {
            playbackUri = uri
            selectedQualityUrl = uri.toString()
            startPlayback(uri, lastPositionMs, usePlaylist = false)
            return
        }
        // Replace only the current media item. This keeps the ExoPlayer instance,
        // MediaSession, listeners, playlist and progress loop alive, so the switch
        // is much faster than tearing down and rebuilding the whole player.
        val resumeAt = current.currentPosition.coerceAtLeast(0L)
        val wasPlaying = current.playWhenReady
        lastPositionMs = resumeAt
        lastSeekTargetMs = null
        // New rendition exposes a fresh track list; re-apply the saved audio/subtitle choice.
        audioPreferenceApplied = false
        subtitlePreferenceApplied = false
        playbackUri = uri
        selectedQualityUrl = uri.toString()
        fallbackSequence = PlaybackFallbackSequence(listOfNotNull(uri.toString()) + fallbackUrls)
        val index = current.currentMediaItemIndex
        if (index in 0 until current.mediaItemCount) {
            current.replaceMediaItem(
                index,
                current.getMediaItemAt(index).buildUpon().setUri(uri).build()
            )
        } else {
            current.setMediaItem(MediaItem.Builder().setUri(uri).build())
        }
        current.prepare()
        if (resumeAt > 0L) current.seekTo(resumeAt)
        current.playWhenReady = wasPlaying && resumePromptPositionMs <= 0L
    }

    private fun startPlayback(
        uri: Uri?,
        resumePositionOverride: Long? = null,
        usePlaylist: Boolean = true,
        forceHls: Boolean = false
    ) {
        if (uri != null && isAllowedMediaUri(uri)) {
            playbackUri = uri
            selectedQualityUrl = uri.toString()
        }
        val previousPlayer = player
        val selector = DefaultTrackSelector(this).apply {
            setParameters(buildUponParameters().setMaxVideoSize(3840, 2160).build())
        }
        trackSelector = selector
        activeTrackSelector = selector
        mediaSession?.release()
        mediaSession = null

        // The user setting is a target/ceiling, not a mandatory 30–60 s buffer.
        // A large minimum buffer keeps the loader saturated on weak Wi-Fi and
        // slows down playback start and quality switches.
        val targetBufferMs = playerPreferences.bufferSeconds().coerceIn(20, 60) * 1_000
        val minBufferMs = (targetBufferMs / 3).coerceIn(8_000, 30_000)
        val maxBufferMs = maxOf(30_000, targetBufferMs)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(minBufferMs, maxBufferMs, 1_000, 2_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val referer = intent.getStringExtra(EXTRA_REFERER)
            ?.takeIf { it.startsWith("https://boosty.to/") }.orEmpty()
        val upstream = DefaultHttpDataSource.Factory()
            .setUserAgent("BoostyTV/0.3 AndroidTV")
            .setDefaultRequestProperties(mapOf("Referer" to referer))
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(20_000)
            .setAllowCrossProtocolRedirects(false)
        val cacheFactory = CacheDataSource.Factory()
            .setCache(PlaybackCache.get(this))
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val exo = ExoPlayer.Builder(this)
            .setTrackSelector(selector)
            .setLoadControl(loadControl)
            .setBandwidthMeter(bandwidthMeter)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(cacheFactory)
                    // Retry transient CDN/network errors before surfacing a failure
                    // and restarting the whole stream.
                    .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(2))
            )
            .build()
        player = exo
        activePlayer = exo
        // Keep the old player visible until the replacement exists, then release it.
        if (previousPlayer != null && previousPlayer !== exo) {
            runCatching { previousPlayer.release() }
        }
        audioPreferenceApplied = false
        subtitlePreferenceApplied = false
        runCatching {
            exo.setPlaybackSpeed(playerPreferences.load(authorKey()).playbackSpeed)
        }
        progressSaveJob?.cancel()
        progressSaveJob = lifecycleScope.launch {
            var secondsSinceDiskSave = 0
            while (player === exo) {
                delay(1_000L)
                if (player !== exo) break
                // The stall watchdog must run while buffering too, not only while
                // isPlaying: otherwise a 0%-buffer stall is never recovered.
                val bufferingStart = bufferingSinceMs
                if (bufferingStart > 0L) {
                    val stalledMs = System.currentTimeMillis() - bufferingStart
                    if (stalledMs > 12_000L) downgradeQualityOnBuffer()
                    if (System.currentTimeMillis() - bufferingStart > 10_000L &&
                        !streamRefreshAttempted && player === exo
                    ) {
                        recoverFromStall(exo)
                    }
                }
                if (exo.isPlaying) {
                    val abrNow = System.currentTimeMillis()
                    if (abrNow - lastAbrCheckMs >= 2_000L) {
                        lastAbrCheckMs = abrNow
                        evaluateAbr(exo)
                    }
                    // Keep an in-memory sample for accurate playlist transitions;
                    // persist to disk only once every ten seconds.
                    val sampledPosition = exo.currentPosition.coerceAtLeast(0L)
                    if (lastSeekTargetMs != null) {
                        val delta = (sampledPosition - lastSampledPositionMs).coerceIn(0L, 2_000L)
                        playedAfterSeekMs += delta
                        val duration = exo.duration.takeIf { it > 0L } ?: lastDurationMs
                        val requiredAfterSeek = requiredPlaybackAfterSeekMs(duration)
                        if (playedAfterSeekMs >= requiredAfterSeek) lastSeekTargetMs = null
                    }
                    lastSampledPositionMs = sampledPosition
                    lastPositionMs = sampledPosition
                    lastDurationMs = exo.duration.takeIf { it > 0L } ?: lastDurationMs
                    secondsSinceDiskSave++
                    if (secondsSinceDiskSave >= 10) {
                        savePosition()
                        secondsSinceDiskSave = 0
                    }
                }
            }
        }
        val sessionIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, NativePlayerActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        mediaSession = MediaSession.Builder(this, exo)
            .setId("boostytv-player")
            .setSessionActivity(sessionIntent)
            .build()

        exo.addAnalyticsListener(object : AnalyticsListener {
            override fun onLoadCompleted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData
            ) {
                StreamHostHealth.reportSuccess(
                    loadEventInfo.dataSpec.uri.toString(),
                    loadEventInfo.bytesLoaded,
                    loadEventInfo.loadDurationMs
                )
            }

            override fun onLoadError(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData,
                error: java.io.IOException,
                wasCanceled: Boolean
            ) {
                if (!wasCanceled) StreamHostHealth.reportFailure(loadEventInfo.dataSpec.uri.toString())
            }
        })

        exo.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                applySavedTrackPreferences(exo, tracks)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                playbackUri?.toString()?.let(StreamHostHealth::reportFailure)
                lastPositionMs = exo.currentPosition.coerceAtLeast(0L)
                mediaId?.let { id ->
                    val duration = exo.duration.takeIf { it > 0L } ?: 0L
                    lifecycleScope.launch { watchProgressRepository.savePosition(id, lastPositionMs, duration) }
                }
                reconnecting = false
                playbackError = describePlaybackError(error)
                android.util.Log.e("BoostyTV.Player", "Playback failed: ${error.errorCodeName}", error)
                logPlaybackDiagnostic("error=${error.errorCodeName} msg=${error.message.orEmpty().take(200)} media=${mediaId.orEmpty()}")
                val resumeAt = exo.currentPosition.coerceAtLeast(0L)
                val currentUrl = playbackUri?.toString().orEmpty()
                if (isParsingError(error) && currentUrl.isNotBlank() && hlsRetriedUrls.add(currentUrl)) {
                    logPlaybackDiagnostic("hls-retry parse-error url-host=${Uri.parse(currentUrl).host.orEmpty()}")
                    startPlayback(playbackUri, resumeAt, usePlaylist = false, forceHls = true)
                    return
                }
                // Do not burn through every fallback URL when the TV has lost the
                // network. Wait for connectivity and continue from the same position.
                if (!isNetworkOnline() || hasCause<java.net.UnknownHostException>(error)) {
                    pendingNetworkRecovery = true
                    reconnecting = true
                    playbackError = null
                    logPlaybackDiagnostic("offline-pause code=${error.errorCodeName} media=${mediaId.orEmpty()}")
                    // Retry shortly even when the framework still reports a
                    // connected network: transient DNS failures often do not
                    // produce an onAvailable callback.
                    scheduleNetworkRetry()
                    return
                }
                failedStreamUrls += currentUrl
                val nextUrl = nextAutoFailoverUrl()
                if (nextUrl != null) {
                    reconnecting = true
                    playbackError = null
                    logPlaybackDiagnostic("failover-next code=${error.errorCodeName} -> host=${Uri.parse(nextUrl).host.orEmpty()}")
                    lifecycleScope.launch {
                        delay(250L)
                        if (!isFinishing && !isDestroyed) {
                            startPlayback(Uri.parse(nextUrl), resumeAt, usePlaylist = false)
                        }
                    }
                    return
                }
                if (!streamRefreshAttempted) {
                    streamRefreshAttempted = true
                    reconnecting = true
                    playbackError = null
                    logPlaybackDiagnostic("stream-refresh start code=${error.errorCodeName} media=${mediaId.orEmpty()}")
                    lifecycleScope.launch {
                        delay(250L)
                        val fresh = runCatching { withTimeoutOrNull(5_000L) { findFreshVideo() } }.getOrNull()
                        if (!isFinishing && !isDestroyed && fresh != null && applyFreshVideo(fresh, resumeAt)) {
                            return@launch
                        }
                        if (!isFinishing && !isDestroyed) {
                            reconnecting = false
                            playbackError = describePlaybackError(error)
                        }
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_BUFFERING) {
                    if (bufferingSinceMs == 0L) bufferingSinceMs = System.currentTimeMillis()
                } else if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                    bufferingSinceMs = 0L
                    if (playbackState == Player.STATE_READY) {
                        reconnecting = false
                        reconnectAttempts = 0
                        applyPendingQualityIfPossible()
                    }
                }
                if (playbackState == Player.STATE_ENDED) {
                    val completedId = mediaId
                    val completedDuration = exo.duration.takeIf { it > 0L } ?: lastDurationMs
                    val completedPosition = exo.currentPosition.coerceAtLeast(0L)
                    playbackCompleted = isConfirmedEnd(completedDuration, completedPosition)
                    if (!completedId.isNullOrBlank()) lifecycleScope.launch {
                        if (playbackCompleted) {
                            watchProgressRepository.markCompleted(completedId, completedDuration)
                        } else {
                            watchProgressRepository.savePosition(completedId, completedPosition, completedDuration)
                        }
                    }
                    if (playbackCompleted) {
                        lastPositionMs = 0L
                        positionKey()?.let { preferences().edit().remove(it).apply() }
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    playbackStarted = true
                    playbackCompleted = false
                    pendingNetworkRecovery = false
                    reconnectJob?.cancel()
                    reconnectJob = null
                    reconnecting = false
                    reconnectAttempts = 0
                    val startedId = mediaId
                    val duration = exo.duration.takeIf { it > 0L } ?: 0L
                    if (!startedId.isNullOrBlank()) lifecycleScope.launch {
                        watchProgressRepository.markStarted(startedId, duration)
                    }
                } else {
                    // Pause, including the pause used while the comments overlay is open.
                    syncWatchTimeCode(exo.currentPosition)
                    savePosition()
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    lastSeekTargetMs = newPosition.positionMs.coerceAtLeast(0L)
                    lastSampledPositionMs = lastSeekTargetMs ?: 0L
                    playedAfterSeekMs = 0L
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val nextId = mediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: mediaId
                val previousId = mediaId
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && nextId == previousId) {
                    // Quality switch replaced the URI of the current item only.
                    return
                }
                if (previousId != null && previousId != nextId && !playbackCompleted) {
                    val previousPosition = lastPositionMs.coerceAtLeast(0L)
                    val previousDuration = lastDurationMs
                    val endedNaturally = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                        isConfirmedEnd(previousDuration, previousPosition)
                    lifecycleScope.launch {
                        if (endedNaturally) {
                            watchProgressRepository.markCompleted(previousId, previousDuration)
                        } else {
                            watchProgressRepository.savePosition(previousId, previousPosition, previousDuration)
                        }
                    }
                }
                mediaId = nextId
                streamRefreshAttempted = false
                failedStreamUrls.clear()
                pendingQualityUrl = null
                lastPositionMs = 0L
                lastDurationMs = 0L
                lastSampledPositionMs = 0L
                lastSeekTargetMs = null
                playedAfterSeekMs = 0L
                playbackStarted = false
                playbackCompleted = false
                val nextProgress = nextId?.let(watchProgressRepository::get)
                    ?.takeUnless { it.completed }?.positionMs ?: 0L
                if (nextProgress > 0L) exo.seekTo(nextProgress)
                if (exo.isPlaying && !nextId.isNullOrBlank()) {
                    playbackStarted = true
                    val duration = exo.duration.takeIf { it > 0L } ?: 0L
                    lifecycleScope.launch { watchProgressRepository.markStarted(nextId, duration) }
                }
            }
        })

        val requestedId = intent.getStringExtra(EXTRA_MEDIA_ID)
        val playlistIds = intent.getStringArrayListExtra(EXTRA_PLAYLIST_IDS) ?: arrayListOf()
        val playlistUrls = intent.getStringArrayListExtra(EXTRA_PLAYLIST_URLS) ?: arrayListOf()
        // Keep each ID attached to its URL while filtering invalid entries. Otherwise a bad
        // URL before the selected item shifts the filtered list and opens the wrong video.
        val playlist = playlistUrls.mapIndexedNotNull { index, url ->
            val itemUri = runCatching { Uri.parse(url) }.getOrNull()
                ?.takeIf(::isAllowedMediaUri) ?: return@mapIndexedNotNull null
            MediaItem.Builder()
                .setMediaId(playlistIds.getOrNull(index) ?: "catalog_$index")
                .setUri(itemUri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(if ((playlistIds.getOrNull(index) ?: "catalog_$index") == requestedId) intent.getStringExtra(EXTRA_MEDIA_TITLE).orEmpty().ifBlank { "Boosty" } else "Boosty")
                        .setArtist("Boosty TV")
                        .build()
                )
                .build()
        }
        val requestedIndex = playlist.indexOfFirst { it.mediaId == requestedId }
            .takeIf { it >= 0 } ?: 0
        if (usePlaylist && playlist.isNotEmpty()) {
            exo.setMediaItems(playlist, requestedIndex, 0L)
        } else if (uri != null && isAllowedMediaUri(uri)) {
            val item = MediaItem.Builder()
                .setMediaId(mediaId ?: requestedId ?: "catalog_single")
                .setUri(uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(intent.getStringExtra(EXTRA_MEDIA_TITLE).orEmpty().ifBlank { "Boosty" })
                        .setArtist("Boosty TV")
                        .build()
                )
                .build()
            if (forceHls) {
                // Some Boosty CDN URLs have no extension but actually serve an
                // HLS manifest, which the progressive extractor cannot parse.
                exo.setMediaSource(HlsMediaSource.Factory(cacheFactory).createMediaSource(item))
            } else {
                exo.setMediaItem(item)
            }
        }
        if (uri != null || (usePlaylist && playlist.isNotEmpty())) {
            exo.prepare()
            val resumeAt = resumePositionOverride?.takeIf { it > 0L }
                ?: intent.getLongExtra(EXTRA_START_POSITION, 0L).takeIf { it > 0L }
                ?: lastPositionMs.takeIf { it > 0L }
                ?: savedPosition()
            if (resumeAt > 0L) exo.seekTo(resumeAt)
            exo.playWhenReady = resumePromptPositionMs <= 0L
        }
    }

    override fun onPause() {
        syncWatchTimeCode(player?.currentPosition ?: lastPositionMs)
        savePosition()
        player?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        if (isFinishing) {
            PersonalLibraryRepository.get(applicationContext).setPlaybackActive(false)
        }
        super.onDestroy()
    }

    private fun preferences() = getSharedPreferences("playback_positions", MODE_PRIVATE)

    private fun positionKey(): String? = mediaId?.let { "position_$it" }

    private fun savedPosition(): Long {
        val id = mediaId ?: return 0L
        watchProgressRepository.get(id)?.let { stored ->
            return if (stored.completed) 0L else stored.positionMs.coerceAtLeast(0L)
        }
        val legacyPostId = intent.getStringExtra("tv.boosty.app.extra.POST_ID")
            ?.takeIf { it.isNotBlank() && it != id }
        val legacy = sequenceOf(
            positionKey(),
            legacyPostId?.let { "position_$it" }
        ).filterNotNull().distinct()
            .mapNotNull { key -> preferences().getLong(key, 0L).takeIf { it > 0L } }
            .firstOrNull() ?: 0L
        if (legacy > 0L) lifecycleScope.launch {
            watchProgressRepository.savePosition(id, legacy, 0L)
            legacyPostId?.let { preferences().edit().remove("position_$it").apply() }
        }
        return legacy
    }

    private fun applySavedTrackPreferences(exo: ExoPlayer, tracks: Tracks) {
        if (!audioPreferenceApplied) {
            val savedAudio = playerPreferences.savedAudioTrack(authorKey())
            if (savedAudio == null) {
                audioPreferenceApplied = true
            } else {
                val match = findTrack(tracks, C.TRACK_TYPE_AUDIO, savedAudio)
                if (match != null) {
                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                        .addOverride(TrackSelectionOverride(match.first, listOf(match.second)))
                        .build()
                    audioPreferenceApplied = true
                }
            }
        }
        if (!subtitlePreferenceApplied) {
            val savedSubtitle = playerPreferences.savedSubtitle(authorKey())
            when {
                savedSubtitle == null -> subtitlePreferenceApplied = true
                savedSubtitle == SUBTITLE_OFF -> {
                    exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .build()
                    subtitlePreferenceApplied = true
                }
                else -> {
                    val match = findTrack(tracks, C.TRACK_TYPE_TEXT, savedSubtitle)
                    if (match != null) {
                        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                            .addOverride(TrackSelectionOverride(match.first, listOf(match.second)))
                            .build()
                        subtitlePreferenceApplied = true
                    }
                }
            }
        }
    }

    private fun findTrack(tracks: Tracks, type: Int, trackKey: String): Pair<TrackGroup, Int>? {
        tracks.groups.forEach { group ->
            if (group.type != type) return@forEach
            for (index in 0 until group.length) {
                if (PlayerTrackPreference.key(group.getTrackFormat(index)) == trackKey) {
                    return group.mediaTrackGroup to index
                }
            }
        }
        return null
    }

    private fun authorKey(): String? {
        val fromReferer = intent.getStringExtra(EXTRA_REFERER).orEmpty()
            .substringAfter("boosty.to/", "")
            .substringBefore('/')
            .takeIf { it.isNotBlank() }
        if (fromReferer != null) return FavoriteCreatorsRepository.canonicalCreatorId(fromReferer)
        return mediaId?.substringBefore(':')?.takeIf { it.isNotBlank() }
    }

    private fun resolveBoostyVideoId() {
        if (boostyVideoId != null) return
        // Keep the coroutine on Main: ExoPlayer must only be touched on its
        // application thread. Only the blocking API call runs on IO.
        lifecycleScope.launch {
            val blog = authorKey() ?: return@launch
            val postId = postIdFromMediaId() ?: return@launch
            val fresh = withContext(Dispatchers.IO) {
                runCatching {
                    withTimeoutOrNull(6_000L) {
                        BoostyApiClient(applicationContext).postById(blog, postId)
                    }
                }.getOrNull()
            } ?: return@launch
            val id = fresh.videoId?.takeIf { it.isNotBlank() } ?: return@launch
            boostyVideoId = id
            logPlaybackDiagnostic("videoId-resolved media=${mediaId.orEmpty()} videoId=$id")
            if (player?.isPlaying == false) {
                syncWatchTimeCode(player?.currentPosition ?: lastPositionMs)
            }
        }
    }

    private fun syncWatchTimeCode(positionMs: Long) {
        val id = boostyVideoId ?: return
        val seconds = (positionMs / 1_000L).coerceAtLeast(0L)
        if (seconds < 5L) return
        if (id == lastSyncedVideoId && kotlin.math.abs(seconds - lastSyncedSecond) < 5L) return
        lastSyncedVideoId = id
        lastSyncedSecond = seconds
        lifecycleScope.launch(Dispatchers.IO) {
            val ok = BoostyApiClient(applicationContext).saveVideoTimeCode(id, seconds)
            if (!ok) logPlaybackDiagnostic("boosty-progress failed media=${mediaId.orEmpty()} time=$seconds")
        }
    }

    private fun savePosition() {
        if (!playbackStarted || playbackCompleted) return
        val id = mediaId ?: return
        val current = player?.currentPosition ?: return
        lastPositionMs = current.coerceAtLeast(0L)
        val duration = player?.duration?.takeIf { it > 0L } ?: lastDurationMs
        lastDurationMs = duration
        lifecycleScope.launch {
            watchProgressRepository.savePosition(id, lastPositionMs, duration)
            withContext(Dispatchers.IO) {
                PersonalLibraryRepository.get(applicationContext).updateQueuePosition(id, lastPositionMs)
            }
        }
    }

    private fun nextAutoFailoverUrl(): String? {
        val currentUrl = selectedQualityUrl ?: playbackUri?.toString()
        val currentLabel = qualityVariants.firstOrNull { it.second == currentUrl }?.first
        val currentHeight = VideoQuality.height(currentLabel.orEmpty()) ?: 0
        fun height(v: Pair<String, String>): Int = VideoQuality.height(v.first) ?: 0
        val available = qualityVariants
            .filter { it.second.isNotBlank() && it.second !in failedStreamUrls && it.second != currentUrl }
            .distinctBy { it.second }
        if (available.isEmpty()) return null
        val ordered = if (currentHeight == 0) {
            listOf("720p", "480p", "360p", "240p", "144p", "1080p", "1440p", "2160p")
                .flatMap { label -> available.filter { it.first == label } }
        } else {
            available.filter { height(it) in 1 until currentHeight }.sortedByDescending { height(it) } +
                available.filter { height(it) == currentHeight } +
                available.filter { height(it) > currentHeight }.sortedBy { height(it) }
        }
        return ordered.firstOrNull()?.second
    }

    private fun acquireWifiLock() {
        if (wifiLock != null) return
        runCatching {
            val manager = applicationContext.getSystemService(WIFI_SERVICE) as? WifiManager ?: return
            @Suppress("DEPRECATION")
            val lock = manager.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "BoostyTV:playback")
            lock.setReferenceCounted(false)
            lock.acquire()
            wifiLock = lock
        }
    }

    private fun releaseWifiLock() {
        val lock = wifiLock ?: return
        wifiLock = null
        runCatching { if (lock.isHeld) lock.release() }
    }

    private fun registerNetworkMonitor() {
        if (networkCallback != null) return
        val manager = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                runOnUiThread {
                    if (pendingNetworkRecovery && !isFinishing && !isDestroyed) {
                        pendingNetworkRecovery = false
                        reconnectAfterNetwork()
                    }
                }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    runOnUiThread {
                        if (pendingNetworkRecovery && !isFinishing && !isDestroyed) {
                            pendingNetworkRecovery = false
                            reconnectAfterNetwork()
                        }
                    }
                }
            }
        }
        runCatching {
            manager.registerNetworkCallback(
                NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build(),
                callback
            )
        }
        networkCallback = callback
    }

    private fun unregisterNetworkMonitor() {
        val callback = networkCallback ?: return
        networkCallback = null
        runCatching {
            getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback)
        }
    }

    private fun isNetworkOnline(): Boolean {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return true
        val network = manager.activeNetwork ?: return false
        return manager.getNetworkCapabilities(network)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private inline fun <reified T : Throwable> hasCause(error: androidx.media3.common.PlaybackException): Boolean {
        var cause: Throwable? = error.cause
        var depth = 0
        while (cause != null && depth++ < 8) {
            if (cause is T) return true
            cause = cause.cause
        }
        return false
    }

    private fun scheduleNetworkRetry() {
        if (isFinishing || isDestroyed) return
        // Keep trying while the player screen is open; after the first few
        // fast attempts fall back to a calm one-minute probe. Restarting the app
        // is never required just to recover connectivity.
        val delayMs = when (reconnectAttempts) {
            0 -> 3_000L
            1 -> 6_000L
            2 -> 12_000L
            3 -> 20_000L
            else -> 60_000L
        }
        reconnectAttempts = (reconnectAttempts + 1).coerceAtMost(20)
        reconnectJob?.cancel()
        reconnectJob = lifecycleScope.launch {
            delay(delayMs)
            if (pendingNetworkRecovery && !isFinishing && !isDestroyed) {
                reconnectAfterNetwork()
            }
        }
    }

    private suspend fun canReachInternet(): Boolean = withContext(Dispatchers.IO) {
        // The interface can be "connected" while DNS is broken. A short probe
        // prevents reopening the player every few seconds against a dead network.
        val task = java.util.concurrent.FutureTask {
            runCatching { java.net.InetAddress.getByName("boosty.to"); true }.getOrDefault(false)
        }
        Thread(task, "boosty-net-probe").apply { isDaemon = true }.start()
        runCatching { task.get(3, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(false)
    }

    private fun reconnectAfterNetwork() {
        if (isFinishing || isDestroyed) return
        if (!isNetworkOnline()) {
            scheduleNetworkRetry()
            return
        }
        lifecycleScope.launch {
            if (!canReachInternet()) {
                reconnecting = true
                scheduleNetworkRetry()
                return@launch
            }
            performNetworkReconnect()
        }
    }

    private fun performNetworkReconnect() {
        if (isFinishing || isDestroyed) return
        val resumeAt = player?.currentPosition?.coerceAtLeast(0L)
            ?.takeIf { it > 0L } ?: lastPositionMs
        reconnecting = true
        playbackError = null
        streamRefreshAttempted = false
        lifecycleScope.launch {
            val fresh = runCatching { withTimeoutOrNull(6_000L) { findFreshVideo() } }.getOrNull()
            if (isFinishing || isDestroyed) return@launch
            if (fresh != null && applyFreshVideo(fresh, resumeAt)) {
                pendingNetworkRecovery = false
                return@launch
            }
            val target: Uri? = nextAutoFailoverUrl()?.let(Uri::parse) ?: playbackUri
            if (target != null) {
                pendingNetworkRecovery = false
                startPlayback(target, resumeAt, usePlaylist = false)
            } else {
                scheduleNetworkRetry()
            }
        }
    }

    private fun evaluateAbr(exo: ExoPlayer) {
        if (isFinishing || isDestroyed || reconnecting) return
        val currentUrl = selectedQualityUrl ?: playbackUri?.toString() ?: return
        if (AdaptiveQuality.isAdaptiveUrl(currentUrl)) {
            lowBandwidthSamples = 0
            return
        }
        // A manually selected fixed quality is a deliberate user choice; Auto is not.
        val preferredLabel = playerPreferences.load().qualityLabel?.let(VideoQuality::normalize)
        if (preferredLabel != null &&
            preferredLabel != VideoQuality.AUTO &&
            preferredLabel != "1080p"
        ) {
            lowBandwidthSamples = 0
            return
        }
        val currentLabel = qualityVariants.firstOrNull { it.second == currentUrl }?.first ?: return
        val estimateKbps = bandwidthMeter.bitrateEstimate / 1_000L
        if (estimateKbps <= 0L) return
        val bufferedAheadMs = (exo.bufferedPosition - exo.currentPosition).coerceAtLeast(0L)
        val currentBitrate = AdaptiveQuality.estimatedBitrateKbps(currentLabel)
        val insufficient = currentBitrate > 0 &&
            estimateKbps * 100L < currentBitrate * 125L &&
            bufferedAheadMs in 0..8_000L
        if (insufficient) lowBandwidthSamples += 1 else lowBandwidthSamples = 0
        val healthy = estimateKbps > currentBitrate * 2L && bufferedAheadMs > 12_000L
        if (healthy) highBandwidthSamples += 1 else highBandwidthSamples = 0
        if (AdaptiveQuality.shouldUpgrade(
                currentLabel,
                estimateKbps,
                bufferedAheadMs,
                highBandwidthSamples,
                adaptiveStream = false,
                manualQuality = false
            ) && System.currentTimeMillis() - lastAbrSwitchMs > 30_000L
        ) {
            val higher = AdaptiveQuality.chooseHigher(currentLabel, qualityVariants.map { it.first }, estimateKbps)
            val higherUrl = higher?.let { label ->
                StreamHostHealth.rank(qualityVariants.filter { it.first == label }.map { it.second }).firstOrNull()
            }
            if (higherUrl != null) {
                lastAbrSwitchMs = System.currentTimeMillis()
                highBandwidthSamples = 0
                logPlaybackDiagnostic("abr-upgrade $currentLabel -> $higher estimate=${estimateKbps}kbps")
                switchQuality(higherUrl)
                return
            }
        }
        if (lowBandwidthSamples < 2) return
        if (!AdaptiveQuality.shouldDowngrade(
                currentLabel,
                estimateKbps,
                bufferedAheadMs,
                lowBandwidthSamples,
                adaptiveStream = false,
                manualQuality = false
            )
        ) return
        if (System.currentTimeMillis() - lastAbrSwitchMs < 20_000L) return
        val lower = AdaptiveQuality.chooseLower(currentLabel, qualityVariants.map { it.first }, estimateKbps) ?: return
        val url = StreamHostHealth.rank(
            qualityVariants.filter { it.first == lower }.map { it.second }
        ).firstOrNull() ?: return
        lastAbrSwitchMs = System.currentTimeMillis()
        lowBandwidthSamples = 0
        logPlaybackDiagnostic("abr-downgrade $currentLabel -> $lower estimate=${estimateKbps}kbps")
        switchQuality(url)
    }

    private fun applyPendingQualityIfPossible() {
        val url = pendingQualityUrl ?: return
        if (!isNetworkOnline()) return
        val current = player
        if (current == null) {
            pendingQualityUrl = null
            startPlayback(Uri.parse(url), lastPositionMs)
            return
        }
        if (current.playbackState == Player.STATE_BUFFERING) return
        pendingQualityUrl = null
        switchQuality(url)
    }

    private fun isParsingError(error: androidx.media3.common.PlaybackException): Boolean =
        error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
            error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED

    private fun isAccessDenied(error: androidx.media3.common.PlaybackException): Boolean {
        var cause: Throwable? = error.cause
        var depth = 0
        while (cause != null && depth++ < 8) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                return cause.responseCode == 401 || cause.responseCode == 403
            }
            cause = cause.cause
        }
        return error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
    }

    private fun postIdFromMediaId(): String? {
        val id = mediaId ?: return null
        return id.split(':').getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    private suspend fun findFreshVideo(): BoostyApiClient.Video? = withContext(Dispatchers.IO) {
        val blog = authorKey() ?: return@withContext null
        val id = mediaId
        val postId = postIdFromMediaId()
        val api = BoostyApiClient(applicationContext)
        val page = runCatching { api.postsPage(blog, limit = 50) }.getOrNull()
        val fromPage = page?.items?.firstOrNull { video ->
            (id != null && (video.id == id || video.id.startsWith("$id:") || id.startsWith("${video.id}:"))) ||
                (postId != null && video.postId == postId)
        }
        if (fromPage != null) return@withContext fromPage
        // History/queue can point to an old post outside the first page.
        postId?.let { runCatching { api.postById(blog, it) }.getOrNull() }
    }

    private fun applyFreshVideo(video: BoostyApiClient.Video, resumeAt: Long): Boolean {
        val ordered = VideoStreamSelector.ordered(video).ifEmpty { video.streamVariants }
        val url = ordered.firstOrNull()?.url ?: video.streamUrl ?: return false
        val uri = runCatching { Uri.parse(url) }.getOrNull()?.takeIf(::isAllowedMediaUri) ?: return false
        qualityVariants = VideoStreamSelector.all(video).ifEmpty { video.streamVariants }
            .map { (label, variantUrl) -> VideoQuality.normalize(label) to variantUrl }
            .filter { (label, _) -> VideoQuality.isOffered(label) }
        fallbackUrls = StreamHostHealth.rank(
            (ordered.map { it.url } + video.streamCandidates)
                .filter { it.startsWith("https://") && it != url }
                .distinct()
        )
        fallbackSequence = PlaybackFallbackSequence(listOf(url) + fallbackUrls)
        failedStreamUrls.clear()
        playbackUri = uri
        selectedQualityUrl = url
        playbackError = null
        autoQualityDowngrades = 0
        logPlaybackDiagnostic("stream-refresh ok media=${mediaId.orEmpty()} variants=${ordered.size}")
        startPlayback(uri, resumeAt, usePlaylist = false)
        return true
    }

    private fun recoverFromStall(exo: ExoPlayer) {
        if (streamRefreshAttempted) return
        streamRefreshAttempted = true
        val resumeAt = exo.currentPosition.coerceAtLeast(0L)
        logPlaybackDiagnostic("stall-refresh start media=${mediaId.orEmpty()}")
        reconnecting = true
        playbackError = null
        lifecycleScope.launch {
            delay(400L)
            val fresh = runCatching { withTimeoutOrNull(6_000L) { findFreshVideo() } }.getOrNull()
            if (!isFinishing && !isDestroyed && fresh != null && applyFreshVideo(fresh, resumeAt)) {
                return@launch
            }
            val next = nextAutoFailoverUrl()
            if (!isFinishing && !isDestroyed) {
                if (next != null) {
                    playbackError = null
                    startPlayback(Uri.parse(next), resumeAt, usePlaylist = false)
                } else {
                    reconnecting = false
                    playbackError = BystiStrings.tr(
                        "Поток остановился. Проверьте сеть и нажмите «Перезагрузить плеер».",
                        "Playback stalled. Check the network and press Retry."
                    )
                }
            }
        }
    }

    private fun restartPlayback() {
        if (!isNetworkOnline()) {
            pendingNetworkRecovery = true
            reconnecting = false
            playbackError = BystiStrings.tr(
                "Нет подключения к интернету. Проверьте Wi-Fi — воспроизведение продолжится автоматически.",
                "No internet connection. Check Wi-Fi — playback will resume automatically."
            )
            return
        }
        val playlistUrls = intent.getStringArrayListExtra(EXTRA_PLAYLIST_URLS).orEmpty()
        val hasPlaylistSource = playlistUrls.any { url ->
            runCatching { Uri.parse(url) }.getOrNull()?.let(::isAllowedMediaUri) == true
        }
        if (playbackUri == null && !hasPlaylistSource) {
            playbackError = BystiStrings.tr("Поток видео недоступен. Вернитесь к описанию и попробуйте открыть видео ещё раз.", "Video stream is unavailable. Go back and try opening the video again.")
            return
        }
        reconnectJob?.cancel()
        reconnectJob = null
        pendingNetworkRecovery = false
        failedStreamUrls.clear()
        val resumeAt = player?.currentPosition?.coerceAtLeast(0L)
            ?.takeIf { it > 0L } ?: lastPositionMs
        lastPositionMs = resumeAt
        savePosition()
        mediaSession?.release()
        mediaSession = null
        player?.release()
        player = null
        activePlayer = null
        activeTrackSelector = null
        playbackError = null
        streamRefreshAttempted = false
        val retryUri = fallbackSequence.restart()?.let(Uri::parse) ?: playbackUri
        startPlayback(retryUri, resumeAt, usePlaylist = false)
    }

    private fun logPlaybackDiagnostic(line: String) {
        runCatching {
            val file = java.io.File(cacheDir, "playback_diagnostics.log")
            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())
            file.appendText("$stamp $line\n")
            if (file.length() > 128 * 1024) {
                val tail = file.readLines().takeLast(200).joinToString("\n", postfix = "\n")
                file.writeText(tail)
            }
            // Mirror to app-specific external storage so a developer can pull it
            // with adb without root and without opening the settings export dialog.
            getExternalFilesDir(null)?.let { dir ->
                val external = java.io.File(dir, "playback_diagnostics.log")
                external.appendText("$stamp $line\n")
                if (external.length() > 128 * 1024) {
                    external.writeText(external.readLines().takeLast(200).joinToString("\n", postfix = "\n"))
                }
            }
        }
    }

    private fun clearSavedPosition() {
        playbackStarted = true
        playbackCompleted = false
        lastPositionMs = 0L
        positionKey()?.let { preferences().edit().remove(it).apply() }
        mediaId?.let { id -> lifecycleScope.launch { watchProgressRepository.reset(id) } }
    }

    private fun isConfirmedEnd(durationMs: Long, positionMs: Long): Boolean =
        isConfirmedPlaybackEnd(durationMs, positionMs, lastSeekTargetMs)

    private fun describePlaybackError(error: androidx.media3.common.PlaybackException): String {
        val details = LinkedHashSet<String>()
        details += error.errorCodeName
        var cause: Throwable? = error.cause
        var depth = 0
        while (cause != null && depth++ < 8) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                details += "HTTP ${cause.responseCode}"
                cause.responseMessage?.takeIf { it.isNotBlank() }?.let { details += it }
            }
            cause.message?.takeIf { it.isNotBlank() }?.let { message ->
                // Avoid leaking signed stream URLs or query tokens into the on-screen diagnostic.
                details += message.substringBefore("?").take(180)
            }
            cause = cause.cause
        }
        return details.joinToString(" · ").ifBlank { BystiStrings.tr("Не удалось получить или обработать видеопоток.", "Could not obtain or process the video stream.") }
    }

    private fun isAllowedMediaUri(uri: Uri?): Boolean =
        uri != null && uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null

    companion object {
        const val EXTRA_STREAM_URL = "tv.boosty.app.extra.STREAM_URL"
        const val EXTRA_FALLBACK_URLS = "tv.boosty.app.extra.FALLBACK_URLS"
        const val EXTRA_QUALITY_URLS = "tv.boosty.app.extra.QUALITY_URLS"
        const val EXTRA_QUALITY_LABELS = "tv.boosty.app.extra.QUALITY_LABELS"
        const val EXTRA_MEDIA_ID = "tv.boosty.app.extra.MEDIA_ID"
        const val EXTRA_VIDEO_ID = "tv.boosty.app.extra.VIDEO_ID"
        const val EXTRA_MEDIA_TITLE = "tv.boosty.app.extra.MEDIA_TITLE"
        const val EXTRA_START_POSITION = "tv.boosty.app.extra.START_POSITION"
        const val EXTRA_REFERER = "tv.boosty.app.extra.REFERER"
        const val EXTRA_PLAYLIST_IDS = "tv.boosty.app.extra.PLAYLIST_IDS"
        const val EXTRA_PLAYLIST_URLS = "tv.boosty.app.extra.PLAYLIST_URLS"
        private const val MIN_RESUME_POSITION_MS = 30_000L
        private const val SUBTITLE_OFF = "off"
        private const val PROGRESS_SAVE_INTERVAL_MS = 10_000L
    }
}

/** Shared bounded cache; Media3 owns cache indexing and eviction. */
private object PlaybackCache {
    private const val MAX_CACHE_BYTES = 128L * 1024L * 1024L
    @Volatile private var instance: SimpleCache? = null

    @Synchronized
    fun get(activity: ComponentActivity): SimpleCache = instance ?: SimpleCache(
        File(activity.cacheDir, "media3-video-cache"),
        LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES),
        StandaloneDatabaseProvider(activity.applicationContext)
    ).also { instance = it }
}
