@file:Suppress("UnsafeOptInUsageError")

package tv.boosty.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import android.os.SystemClock
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
import tv.boosty.player.VideoQuality
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

private val PlayerText = Color.White

@OptIn(androidx.media3.common.util.UnstableApi::class, ExperimentalComposeUiApi::class)
@Composable
fun ComposePlayerScreen(
    player: ExoPlayer,
    trackSelector: DefaultTrackSelector,
    mediaTitle: String,
    accentColor: Int,
    backgroundOverlay: String = "dark",
    initialError: String? = null,
    reconnecting: Boolean = false,
    resumePositionMs: Long = 0L,
    qualityVariants: List<Pair<String, String>> = emptyList(),
    selectedQualityUrl: String? = null,
    authorKey: String? = null,
    onSelectQuality: (String) -> Unit = {},
    onResumeDecision: (Boolean) -> Unit = {},
    onExit: () -> Unit,
    onRetryPlayback: () -> Unit,
    onBackToDescription: () -> Unit
) {
    val accent = Color(accentColor)
    val panelSurface = playerPanelSurface(backgroundOverlay, accent)
    val panelBorder = accent.copy(alpha = 0.58f)
    var controlsVisible by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf<PlayerPanelType?>(null) }
    var error by remember { mutableStateOf(initialError) }
    var position by remember { mutableLongStateOf(player.currentPosition.coerceAtLeast(0L)) }
    var duration by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(player.isPlaying) }
    var buffering by remember { mutableStateOf(player.playbackState == Player.STATE_BUFFERING) }
    var dragging by remember { mutableStateOf(false) }
    var seekValue by remember { mutableFloatStateOf(0f) }
    var seekPreview by remember { mutableStateOf<RemoteSeek.Preview?>(null) }
    val remoteSeek = remember { RemoteSeek() }
    val seekScope = rememberCoroutineScope()
    var seekReleaseJob by remember { mutableStateOf<Job?>(null) }
    var sleepTimerJob by remember { mutableStateOf<Job?>(null) }
    var sleepTimerMinutes by remember { mutableStateOf<Int?>(null) }
    var seekKeyDown by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val rootFocusRequester = remember { FocusRequester() }
    val sliderFocusRequester = remember { FocusRequester() }
    val errorPrimaryFocusRequester = remember { FocusRequester() }
    val settingsButtonFocusRequester = remember { FocusRequester() }
    var settingsWasOpen by remember { mutableStateOf(false) }
    var sliderFocused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val playerPreferences = remember(context) { PlayerPreferences(context) }
    val online = rememberNetworkState()
    val initialOptions = remember { playerPreferences.load(authorKey) }
    var playerView by remember { mutableStateOf<PlayerView?>(null) }
    var statsText by remember { mutableStateOf("") }
    var droppedFrames by remember { mutableLongStateOf(0L) }
    val initialScale = initialOptions.videoScale.id
    var scaleMode by remember { mutableStateOf(initialScale) }
    var seekStepSeconds by remember { mutableIntStateOf(initialOptions.seekStepSeconds) }
    var endAction by remember { mutableStateOf(initialOptions.endAction.id) }
    var sleepAtEnd by remember { mutableStateOf(false) }
    var nextUpVisible by remember { mutableStateOf(false) }
    var nextUpRemaining by remember { mutableIntStateOf(10) }
    var lastBackAtMs by remember { mutableLongStateOf(0L) }
    var navAction by remember { mutableStateOf(playerPreferences.navAction()) }
    DisposableEffect(player) {
        val analytics = object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onDroppedVideoFrames(
                eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
                droppedFramesCount: Int,
                elapsedMs: Long
            ) {
                droppedFrames += droppedFramesCount
            }
        }
        player.addAnalyticsListener(analytics)
        onDispose {
            player.removeAnalyticsListener(analytics)
            playerView = null
        }
    }
    LaunchedEffect(panel) {
        while (panel == PlayerPanelType.Stats) {
            val format = player.videoFormat
            val audio = player.audioFormat
            val buffered = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L)
            statsText = buildString {
                append(BystiStrings.tr("Разрешение: ", "Resolution: "))
                append(if (format != null && format.width > 0) "${format.width}×${format.height}" else "—")
                append(BystiStrings.tr("\nКодек видео: ", "\nVideo codec: "))
                append(format?.sampleMimeType?.substringAfter('/')?.uppercase() ?: format?.codecs ?: "—")
                append(BystiStrings.tr("\nЧастота кадров: ", "\nFrame rate: "))
                append(if (format != null && format.frameRate > 0f) "${"%.2f".format(format.frameRate)} fps" else "—")
                append(BystiStrings.tr("\nБитрейт видео: ", "\nVideo bitrate: "))
                append(if (format != null && format.bitrate > 0) "${format.bitrate / 1000} кбит/с" else "—")
                append(BystiStrings.tr("\nАудио: ", "\nAudio: "))
                append(
                    when {
                        audio == null -> "—"
                        audio.sampleRate > 0 && audio.channelCount > 0 ->
                            "${audio.sampleMimeType?.substringAfter('/')?.uppercase() ?: audio.codecs ?: "AUDIO"} · ${audio.sampleRate / 1000.0} kHz · ${audio.channelCount}ch"
                        else -> audio.sampleMimeType?.substringAfter('/')?.uppercase() ?: audio.codecs ?: "—"
                    }
                )
                append(BystiStrings.tr("\nБитрейт аудио: ", "\nAudio bitrate: "))
                append(if (audio != null && audio.bitrate > 0) "${audio.bitrate / 1000} кбит/с" else "—")
                append(BystiStrings.tr("\nБуфер: ${buffered / 1000} с", "\nBuffer: ${buffered / 1000} s"))
                append(BystiStrings.tr("\nПропущено кадров: $droppedFrames", "\nDropped frames: $droppedFrames"))
                append(BystiStrings.tr("\nСкорость: ${"%.2f".format(player.playbackParameters.speed)}×", "\nSpeed: ${"%.2f".format(player.playbackParameters.speed)}×"))
                append(BystiStrings.tr("\nСостояние: ", "\nState: "))
                append(
                    when (player.playbackState) {
                        Player.STATE_BUFFERING -> BystiStrings.tr("буферизация", "buffering")
                        Player.STATE_READY -> if (player.isPlaying) BystiStrings.tr("воспроизведение", "playing") else BystiStrings.tr("пауза", "paused")
                        Player.STATE_ENDED -> BystiStrings.tr("завершено", "ended")
                        else -> BystiStrings.tr("ожидание", "idle")
                    }
                )
            }
            delay(1_000L)
        }
    }

    LaunchedEffect(endAction, sleepAtEnd) {
        player.setPauseAtEndOfMediaItems(endAction != "next" || sleepAtEnd)
    }
    LaunchedEffect(nextUpVisible) {
        if (!nextUpVisible) return@LaunchedEffect
        nextUpRemaining = 10
        while (nextUpRemaining > 0) {
            delay(1_000L)
            nextUpRemaining -= 1
        }
        if (!nextUpVisible) return@LaunchedEffect
        when {
            sleepAtEnd -> {
                player.pause()
                sleepAtEnd = false
                sleepTimerMinutes = null
            }
            endAction == "repeat" -> {
                player.seekTo(0L)
                player.play()
            }
            endAction == "close" -> onExit()
            endAction == "next" && player.hasNextMediaItem() -> {
                player.seekToNextMediaItem()
                player.play()
            }
            else -> player.pause()
        }
        nextUpVisible = false
    }
    DisposableEffect(player) {
        val sleepListener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    sleepTimerJob?.cancel()
                    sleepTimerJob = null
                    if (sleepAtEnd) sleepTimerMinutes = null
                }
            }

            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                nextUpVisible = false
                nextUpRemaining = 10
            }
        }
        player.addListener(sleepListener)
        onDispose {
            player.removeListener(sleepListener)
            sleepTimerJob?.cancel()
        }
    }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(controlsVisible, panel) {
        if (panel != null) settingsWasOpen = true
        if (!controlsVisible) {
            runCatching { rootFocusRequester.requestFocus() }
        } else if (panel == null) {
            delay(120)
            if (settingsWasOpen) {
                settingsWasOpen = false
                runCatching { settingsButtonFocusRequester.requestFocus() }
            } else runCatching { focusRequester.requestFocus() }
        }
    }
    LaunchedEffect(initialError) {
        error = initialError
    }
    LaunchedEffect(player) {
        while (true) {
            if (!dragging) {
                position = player.currentPosition.coerceAtLeast(0L)
                duration = player.duration.takeIf { it > 0L } ?: 0L
                seekValue = position.toFloat()
            }
            playing = player.isPlaying
            buffering = player.playbackState == Player.STATE_BUFFERING
            if (!player.isCurrentMediaItemLive && duration > 0L && error == null) {
                val remaining = ((duration - position).coerceAtLeast(0L) / 1_000L)
                val hasNext = player.hasNextMediaItem()
                val offer = remaining <= 10L && (endAction == "next" && hasNext || endAction != "next")
                if (offer && !nextUpVisible) nextUpVisible = true
                if (!offer && nextUpVisible && remaining > 10L) nextUpVisible = false
            } else if (nextUpVisible) {
                nextUpVisible = false
            }
            delay(400)
        }
    }
    LaunchedEffect(controlsVisible, panel, playing) {
        if (controlsVisible && panel == null && playing) {
            delay(5_500)
            controlsVisible = false
        }
    }
    LaunchedEffect(error) {
        if (error != null && !reconnecting) {
            controlsVisible = true
            delay(100)
            runCatching { errorPrimaryFocusRequester.requestFocus() }
        }
    }
    BackHandler {
        if (remoteSeek.isActive) {
            seekReleaseJob?.cancel()
            seekKeyDown = false
            remoteSeek.cancel()
            seekPreview = null
            dragging = false
        }
        when {
            panel != null && panel != PlayerPanelType.Settings -> panel = PlayerPanelType.Settings
            panel == PlayerPanelType.Settings -> panel = null
            error != null -> onBackToDescription()
            controlsVisible -> {
                controlsVisible = false
                lastBackAtMs = SystemClock.uptimeMillis()
            }
            else -> {
                val now = SystemClock.uptimeMillis()
                if (lastBackAtMs > 0L && now - lastBackAtMs <= 2_500L) {
                    onExit()
                } else {
                    controlsVisible = true
                    lastBackAtMs = now
                }
            }
        }
    }

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                val seekDirection = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> 0
                }
                val confirmNext = event.type == KeyEventType.KeyDown &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)
                if (nextUpVisible && confirmNext && endAction == "next") {
                    if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                        player.play()
                    }
                    nextUpVisible = false
                    true
                } else if (event.type == KeyEventType.KeyUp && seekDirection != 0 &&
                    remoteSeek.isActive && remoteSeek.currentDirection == seekDirection) {
                    seekKeyDown = false
                    val now = SystemClock.uptimeMillis()
                    if (remoteSeek.isHolding || remoteSeek.heldFor(now) >= RemoteSeek.HOLD_START_MS) {
                        seekReleaseJob?.cancel()
                        seekPreview = remoteSeek.repeat(
                            eventTimeMs = now,
                            durationMs = player.duration.takeIf { it > 0L } ?: 0L
                        )
                        remoteSeek.commit(now)?.let { target ->
                            player.seekTo(target)
                            position = target
                            seekValue = target.toFloat()
                            dragging = false
                        }
                        seekScope.launch {
                            delay(1_000)
                            if (!remoteSeek.isActive) seekPreview = null
                        }
                    } else {
                        // Coalesce rapid taps; a following press extends the same virtual target.
                        seekReleaseJob?.cancel()
                        seekReleaseJob = seekScope.launch {
                            delay(350)
                            remoteSeek.commit(SystemClock.uptimeMillis())?.let { target ->
                                player.seekTo(target)
                                position = target
                                seekValue = target.toFloat()
                                dragging = false
                            }
                            delay(1_000)
                            seekPreview = null
                        }
                    }
                    true
                } else if (event.type == KeyEventType.KeyDown && panel == null && event.key == Key.MediaPlayPause) {
                    if (player.isPlaying) player.pause() else player.play()
                    true
                } else if (event.type == KeyEventType.KeyDown && panel == null &&
                    (event.key == Key.MediaFastForward || event.key == Key.MediaRewind) &&
                    player.isCurrentMediaItemSeekable && !player.isCurrentMediaItemLive) {
                    val delta = if (event.key == Key.MediaFastForward) seekStepSeconds else -seekStepSeconds
                    val target = (player.currentPosition + delta * 1_000L)
                        .coerceIn(0L, player.duration.takeIf { it > 0L } ?: player.currentPosition)
                    player.seekTo(target)
                    position = target
                    seekValue = target.toFloat()
                    controlsVisible = true
                    true
                } else if (event.type == KeyEventType.KeyDown && panel == null && event.key == Key.ChannelUp) {
                    if (navAction == "seek") {
                        val target = (player.currentPosition + seekStepSeconds * 1_000L)
                            .coerceIn(0L, player.duration.takeIf { it > 0L } ?: player.currentPosition)
                        player.seekTo(target)
                        position = target
                        seekValue = target.toFloat()
                        controlsVisible = true
                        true
                    } else if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                        player.play()
                        true
                    } else false
                } else if (event.type == KeyEventType.KeyDown && panel == null && event.key == Key.ChannelDown) {
                    if (navAction == "seek") {
                        val target = (player.currentPosition - seekStepSeconds * 1_000L)
                            .coerceAtLeast(0L)
                        player.seekTo(target)
                        position = target
                        seekValue = target.toFloat()
                        controlsVisible = true
                        true
                    } else if (player.hasPreviousMediaItem()) {
                        player.seekToPreviousMediaItem()
                        player.play()
                        true
                    } else false
                } else if (event.type != KeyEventType.KeyDown) {
                    false
                } else if (seekDirection != 0 && (!controlsVisible || sliderFocused) && panel == null && error == null &&
                    player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) &&
                    player.isCurrentMediaItemSeekable && !player.isCurrentMediaItemLive) {
                    val now = SystemClock.uptimeMillis()
                    val first = !seekKeyDown
                    if (first) {
                        seekReleaseJob?.cancel()
                        seekReleaseJob = null
                        seekKeyDown = true
                        seekPreview = remoteSeek.press(
                            direction = seekDirection,
                            eventTimeMs = now,
                            positionMs = player.currentPosition.coerceAtLeast(0L),
                            durationMs = player.duration.takeIf { it > 0L } ?: 0L,
                            firstEvent = true
                        )
                    } else {
                        seekPreview = remoteSeek.repeat(
                            eventTimeMs = now,
                            durationMs = player.duration.takeIf { it > 0L } ?: 0L
                        )
                    }
                    seekPreview?.let { preview ->
                        position = preview.targetMs
                        seekValue = preview.targetMs.toFloat()
                        dragging = true
                    }
                    true
                } else when (event.key) {
                    Key.Menu -> { controlsVisible = !controlsVisible; panel = null; true }
                    Key.MediaPlayPause, Key.HeadsetHook -> {
                        if (player.isPlaying) player.pause() else player.play()
                        controlsVisible = true
                        true
                    }
                    Key.MediaPlay -> { player.play(); controlsVisible = true; true }
                    Key.MediaPause -> { player.pause(); controlsVisible = true; true }
                    Key.MediaFastForward, Key.MediaSkipForward -> {
                        val target = player.currentPosition + 30_000L
                        player.seekTo(if (player.duration > 0) target.coerceAtMost(player.duration) else target)
                        controlsVisible = true
                        true
                    }
                    Key.MediaRewind, Key.MediaSkipBackward -> {
                        player.seekTo((player.currentPosition - 30_000L).coerceAtLeast(0L))
                        controlsVisible = true
                        true
                    }
                    Key.MediaNext, Key.ChannelUp -> {
                        if (player.hasNextMediaItem()) player.seekToNextMediaItem()
                        true
                    }
                    Key.MediaPrevious, Key.ChannelDown -> {
                        if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
                        true
                    }
                    Key.Zero, Key.One, Key.Two, Key.Three, Key.Four,
                    Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine -> {
                        if (player.duration > 0L &&
                            player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) &&
                            player.isCurrentMediaItemSeekable && !player.isCurrentMediaItemLive) {
                            val digit = when (event.key) {
                                Key.Zero -> 0
                                Key.One -> 1
                                Key.Two -> 2
                                Key.Three -> 3
                                Key.Four -> 4
                                Key.Five -> 5
                                Key.Six -> 6
                                Key.Seven -> 7
                                Key.Eight -> 8
                                else -> 9
                            }
                            player.seekTo(player.duration / 10L * digit)
                            controlsVisible = true
                            true
                        } else false
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (!controlsVisible) { controlsVisible = true; true } else false
                    }
                    else -> false
                }
            }
    ) {
        if (resumePositionMs > 0L) {
            AlertDialog(
                onDismissRequest = { onResumeDecision(true) },
                title = { Text(BystiStrings.tr("Продолжить просмотр?", "Continue watching?")) },
                text = {
                    Text(
                        BystiStrings.tr(
                            "Вы остановились на ${formatPlayerTime(resumePositionMs)}. Продолжить с этого места или начать сначала?",
                            "You stopped at ${formatPlayerTime(resumePositionMs)}. Continue from here or start over?"
                        )
                    )
                },
                confirmButton = {
                    TextButton(onClick = { onResumeDecision(true) }) {
                        Text(BystiStrings.tr("Продолжить", "Continue"))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { onResumeDecision(false) }) {
                        Text(BystiStrings.tr("С начала", "Start over"))
                    }
                },
                containerColor = panelSurface,
                titleContentColor = PlayerText,
                textContentColor = PlayerText
            )
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    controllerAutoShow = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    keepScreenOn = true
                    resizeMode = scaleMode.toResizeMode()
                    this.player = player
                    playerView = this
                }
            },
            update = { view ->
                if (view.player !== player) view.player = player
                view.resizeMode = scaleMode.toResizeMode()
            }
        )

        if (!online && error == null) {
            Row(
                Modifier.align(Alignment.TopEnd)
                    .padding(end = 34.dp, top = 24.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xCC4A1414))
                    .border(1.dp, Color(0xFFFF7A7A), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BystiIconView(BystiIcon.Wifi, tint = Color(0xFFFFB4B4), modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    BystiStrings.tr("Нет сети", "No network"),
                    color = Color(0xFFFFB4B4),
                    fontSize = 12.sp
                )
            }
        }

        if (reconnecting && error == null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xD91A1A1F))
                    .border(1.dp, accent.copy(alpha = 0.62f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BystiIconView(BystiIcon.Refresh, tint = accent, modifier = Modifier.size(14.dp))
                Text(
                    BystiStrings.tr("Переподключение к потоку…", "Reconnecting to the stream…"),
                    color = PlayerText,
                    fontSize = 13.sp
                )
            }
        }

        if (buffering && error == null && seekPreview == null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    if (online) BystiStrings.tr("Загрузка видео…", "Loading video…")
                    else BystiStrings.tr("Нет подключения к сети", "No network connection"),
                    color = Color.White,
                    fontSize = 16.sp
                )
                if (online) {
                    val bufferedSeconds = ((player.bufferedPosition - player.currentPosition).coerceAtLeast(0L) / 1_000L)
                    Text(
                        BystiStrings.tr("Буфер: $bufferedSeconds с", "Buffer: $bufferedSeconds s"),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp
                    )
                } else {
                    Text(
                        BystiStrings.tr("Проверьте Wi-Fi и повторите", "Check Wi-Fi and retry"),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp
                    )
                }
            }
        }

        if (seekPreview != null && error == null) {
            Column(
                modifier = Modifier.align(Alignment.Center)
                    .width(260.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(panelSurface)
                    .border(1.dp, panelBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (seekPreview!!.direction < 0) "◀" else "▶", color = accent, fontSize = 22.sp)
                    Column {
                        Text(formatSeekDelta(seekPreview!!.deltaMs), color = PlayerText, fontSize = 22.sp)
                        Text(
                            formatPlayerTime(seekPreview!!.targetMs) +
                                if (seekPreview!!.durationMs > 0L) " / " + formatPlayerTime(seekPreview!!.durationMs) else "",
                            color = PlayerText.copy(alpha = 0.78f),
                            fontSize = 13.sp
                        )
                    }
                }
                val previewProgress = if (seekPreview!!.durationMs > 0L) {
                    (seekPreview!!.targetMs.toFloat() / seekPreview!!.durationMs.toFloat()).coerceIn(0f, 1f)
                } else 0f
                Box(
                    Modifier.fillMaxWidth().height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.22f))
                ) {
                    Box(
                        Modifier.fillMaxWidth(previewProgress).height(5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(accent)
                    )
                }
            }
        }

        if (nextUpVisible && error == null) {
            val nextIndex = player.currentMediaItemIndex + 1
            val nextTitle = if (nextIndex in 0 until player.mediaItemCount) {
                player.getMediaItemAt(nextIndex).mediaMetadata.title?.toString()
            } else null
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 40.dp, bottom = 170.dp)
                    .width(340.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xE6121216))
                    .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    if (endAction == "next") BystiStrings.tr("ДАЛЕЕ", "UP NEXT") else BystiStrings.tr("ЗАВЕРШЕНИЕ", "FINISHED"),
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    nextTitle?.takeIf { it.isNotBlank() } ?: BystiStrings.tr("Конец видео", "End of video"),
                    color = PlayerText,
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2
                )
                Text(
                    when (endAction) {
                        "next" -> BystiStrings.tr(
                            "Автозапуск через $nextUpRemaining с · OK — сейчас",
                            "Autoplay in $nextUpRemaining s · OK — now"
                        )
                        "repeat" -> BystiStrings.tr("Повтор через $nextUpRemaining с", "Repeating in $nextUpRemaining s")
                        "close" -> BystiStrings.tr("Плеер закроется через $nextUpRemaining с", "Player closes in $nextUpRemaining s")
                        else -> BystiStrings.tr("Пауза через $nextUpRemaining с", "Pausing in $nextUpRemaining s")
                    },
                    color = PlayerText.copy(alpha = 0.66f),
                    fontSize = 11.sp
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible && error == null,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize()) {
                Row(
                    Modifier.align(Alignment.TopStart).padding(start = 34.dp, top = 24.dp, end = 34.dp)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        mediaTitle.ifBlank { "Boosty" },
                        color = PlayerText,
                        fontSize = 20.sp,
                        maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp))
                            .background(Color(0xA6000000))
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                    Spacer(Modifier.weight(1f))
                }

                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.42f to Color.Black.copy(alpha = 0.52f),
                                1f to Color.Black.copy(alpha = 0.92f)
                            )
                        )
                        .padding(start = 26.dp, end = 26.dp, top = 20.dp, bottom = 12.dp)
                ) {
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xB3121216))
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        ThinSeekBar(
                            positionMs = if (dragging) seekValue.toLong() else position,
                            durationMs = duration,
                            bufferedMs = player.bufferedPosition,
                            stepMs = seekStepSeconds * 1_000L,
                            accent = accent,
                            focused = sliderFocused,
                            onSeek = { target ->
                                player.seekTo(target)
                                position = target
                                seekValue = target.toFloat()
                                dragging = false
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(sliderFocusRequester)
                                .onFocusChanged { sliderFocused = it.isFocused }
                        )
                        Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                formatPlayerTime(if (dragging) seekValue.toLong() else position),
                                color = PlayerText.copy(alpha = 0.82f),
                                fontSize = 11.sp
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                formatPlayerTime(duration),
                                color = PlayerText.copy(alpha = 0.62f),
                                fontSize = 11.sp
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (player.hasPreviousMediaItem()) {
                                PlayerIconButton(
                                    icon = BystiIcon.SkipPrevious,
                                    size = 34.dp,
                                    onClick = { player.seekToPreviousMediaItem() },
                                    modifier = Modifier.focusProperties { up = sliderFocusRequester }
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            PlayerIconButton(
                                text = "−$seekStepSeconds",
                                size = 34.dp,
                                onClick = {
                                    val target = (player.currentPosition - seekStepSeconds * 1_000L).coerceAtLeast(0L)
                                    player.seekTo(target)
                                    position = target
                                    seekValue = target.toFloat()
                                },
                                modifier = Modifier.focusProperties { up = sliderFocusRequester }
                            )
                            Spacer(Modifier.width(8.dp))
                            PlayerIconButton(
                                icon = if (playing) BystiIcon.Pause else BystiIcon.Play,
                                primary = true,
                                size = 44.dp,
                                onClick = { if (player.isPlaying) player.pause() else player.play() },
                                modifier = Modifier
                                    .focusRequester(focusRequester)
                                    .focusProperties { up = sliderFocusRequester }
                            )
                            Spacer(Modifier.width(8.dp))
                            PlayerIconButton(
                                text = "+$seekStepSeconds",
                                size = 34.dp,
                                onClick = {
                                    val target = (player.currentPosition + seekStepSeconds * 1_000L)
                                        .let { if (duration > 0L) it.coerceAtMost(duration) else it }
                                    player.seekTo(target)
                                    position = target
                                    seekValue = target.toFloat()
                                },
                                modifier = Modifier.focusProperties { up = sliderFocusRequester }
                            )
                            if (player.hasNextMediaItem()) {
                                Spacer(Modifier.width(8.dp))
                                PlayerIconButton(
                                    icon = BystiIcon.SkipNext,
                                    size = 34.dp,
                                    onClick = { player.seekToNextMediaItem() },
                                    modifier = Modifier.focusProperties { up = sliderFocusRequester }
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            PlayerIconButton(
                                icon = BystiIcon.Settings,
                                size = 34.dp,
                                onClick = { panel = PlayerPanelType.Settings },
                                modifier = Modifier
                                    .focusRequester(settingsButtonFocusRequester)
                                    .focusProperties { up = sliderFocusRequester }
                            )
                        }
                    }
                }
            }
        }

        if (panel != null && error == null) {
            PlayerSettingsPanel(
                type = panel!!,
                player = player,
                selector = trackSelector,
                accent = accent,
                backgroundOverlay = backgroundOverlay,
                sleepTimerMinutes = sleepTimerMinutes,
                qualityVariants = qualityVariants,
                selectedQualityUrl = selectedQualityUrl,
                authorKey = authorKey,
                navAction = navAction,
                onSelectNavAction = { value ->
                    navAction = value
                    playerPreferences.saveNavAction(value)
                },
                onSelectQuality = onSelectQuality,
                statsText = statsText,
                scaleMode = scaleMode,
                onSelectScale = { mode ->
                    scaleMode = mode
                    playerView?.resizeMode = mode.toResizeMode()
                    playerPreferences.saveScale(tv.boosty.player.VideoScale.fromId(mode))
                },
                seekStepSeconds = seekStepSeconds,
                onSelectSeekStep = { seconds ->
                    seekStepSeconds = seconds
                    playerPreferences.saveSeekStep(seconds)
                },
                endAction = endAction,
                onSelectEndAction = { id ->
                    endAction = id
                    playerPreferences.saveEndAction(tv.boosty.player.EndAction.fromId(id))
                },
                onSetSleepTimer = { minutes ->
                    sleepTimerJob?.cancel()
                    sleepTimerJob = null
                    sleepAtEnd = false
                    when {
                        minutes == 0 -> sleepTimerMinutes = null
                        minutes == -1 -> {
                            sleepAtEnd = true
                            sleepTimerMinutes = -1
                        }
                        minutes > 0 -> {
                            sleepTimerMinutes = minutes
                            sleepTimerJob = seekScope.launch {
                                delay(minutes * 60_000L)
                                player.pause()
                                sleepTimerMinutes = null
                                sleepTimerJob = null
                            }
                        }
                    }
                    panel = PlayerPanelType.Settings
                },
                onClose = {
                    panel = if (panel == PlayerPanelType.Settings) null else PlayerPanelType.Settings
                },
                onOpen = { panel = it }
            )
        }

        if (error != null && !reconnecting) {
            Column(
                Modifier.align(Alignment.Center).fillMaxWidth(0.72f)
                    .clip(RoundedCornerShape(22.dp)).background(panelSurface)
                    .border(1.dp, panelBorder, RoundedCornerShape(22.dp))
                    .padding(30.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(BystiStrings.tr("Не удалось запустить видео", "Could not start video"), color = PlayerText, fontSize = 24.sp)
                Text(error.orEmpty(), color = Color.LightGray, fontSize = 15.sp, modifier = Modifier.padding(top = 12.dp, bottom = 22.dp))
                PlayerAction(
                    "↻ Перезагрузить плеер и продолжить",
                    accent,
                    onClick = onRetryPlayback,
                    large = true,
                    modifier = Modifier.focusRequester(errorPrimaryFocusRequester)
                )
                PlayerAction("← Назад к описанию", accent, onClick = onBackToDescription, compact = true)
            }
        }
    }
}

private enum class PlayerPanelType { Settings, Quality, Audio, Subtitles, Speed, SeekStep, EndAction, NavAction, Buffer, Sleep, Scale, Stats }

private fun autoKind(url: String): String = when {
    url.contains(".m3u8", ignoreCase = true) -> "HLS"
    url.contains(".mpd", ignoreCase = true) -> "DASH"
    url.contains(".mp4", ignoreCase = true) -> "MP4"
    else -> "CDN"
}

private fun String.toResizeMode(): Int = when (this) {
    "fill" -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
    "zoom" -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
}

@OptIn(androidx.media3.common.util.UnstableApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun PlayerSettingsPanel(
    type: PlayerPanelType,
    player: ExoPlayer,
    selector: DefaultTrackSelector,
    accent: Color,
    backgroundOverlay: String,
    sleepTimerMinutes: Int?,
    qualityVariants: List<Pair<String, String>>,
    selectedQualityUrl: String?,
    authorKey: String?,
    navAction: String,
    onSelectNavAction: (String) -> Unit,
    statsText: String,
    scaleMode: String,
    onSelectScale: (String) -> Unit,
    seekStepSeconds: Int,
    onSelectSeekStep: (Int) -> Unit,
    endAction: String,
    onSelectEndAction: (String) -> Unit,
    onSelectQuality: (String) -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onClose: () -> Unit,
    onOpen: (PlayerPanelType) -> Unit
) {
    val context = LocalContext.current
    val panelFocusRequester = remember { FocusRequester() }
    val rootFocusRequesters = remember {
        mapOf(
            PlayerPanelType.Quality to FocusRequester(),
            PlayerPanelType.Audio to FocusRequester(),
            PlayerPanelType.Subtitles to FocusRequester(),
            PlayerPanelType.Speed to FocusRequester(),
            PlayerPanelType.SeekStep to FocusRequester(),
            PlayerPanelType.EndAction to FocusRequester(),
            PlayerPanelType.NavAction to FocusRequester(),
            PlayerPanelType.Buffer to FocusRequester(),
            PlayerPanelType.Sleep to FocusRequester(),
            PlayerPanelType.Scale to FocusRequester(),
            PlayerPanelType.Stats to FocusRequester()
        )
    }
    var returnFocusType by remember { mutableStateOf(PlayerPanelType.Quality) }
    LaunchedEffect(type) {
        delay(100)
        runCatching {
            if (type == PlayerPanelType.Settings) {
                rootFocusRequesters[returnFocusType]?.requestFocus()
            } else panelFocusRequester.requestFocus()
        }
    }
    val playerPreferences = remember(context) { PlayerPreferences(context) }
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    val speedLabels = listOf("0,5×", "0,75×", "1×", "1,25×", "1,5×", "2×")
    val bufferSeconds = playerPreferences.bufferSeconds()
    val title = when (type) {
        PlayerPanelType.Settings -> BystiStrings.tr("Настройки плеера", "Player settings")
        PlayerPanelType.Quality -> BystiStrings.tr("Качество видео", "Video quality")
        PlayerPanelType.Audio -> BystiStrings.tr("Аудиодорожка", "Audio track")
        PlayerPanelType.Subtitles -> BystiStrings.tr("Субтитры", "Subtitles")
        PlayerPanelType.Speed -> BystiStrings.tr("Скорость воспроизведения", "Playback speed")
        PlayerPanelType.SeekStep -> BystiStrings.tr("Шаг перемотки", "Seek step")
        PlayerPanelType.EndAction -> BystiStrings.tr("Окончание видео", "End of video")
        PlayerPanelType.NavAction -> BystiStrings.tr("Кнопки CH±", "CH± buttons")
        PlayerPanelType.Buffer -> BystiStrings.tr("Размер буфера", "Buffer size")
        PlayerPanelType.Sleep -> BystiStrings.tr("Таймер сна", "Sleep timer")
        PlayerPanelType.Scale -> BystiStrings.tr("Формат экрана", "Screen format")
        PlayerPanelType.Stats -> BystiStrings.tr("Статистика потока", "Stream statistics")
    }
    val options = listOf(
        BystiStrings.tr("Качество видео", "Video quality") to PlayerPanelType.Quality,
        BystiStrings.tr("Аудиодорожка", "Audio track") to PlayerPanelType.Audio,
        BystiStrings.tr("Субтитры", "Subtitles") to PlayerPanelType.Subtitles,
        BystiStrings.tr("Скорость воспроизведения", "Playback speed") to PlayerPanelType.Speed,
        BystiStrings.tr("Шаг перемотки", "Seek step") to PlayerPanelType.SeekStep,
        BystiStrings.tr("Окончание видео", "End of video") to PlayerPanelType.EndAction,
        BystiStrings.tr("Кнопки CH±", "CH± buttons") to PlayerPanelType.NavAction,
        BystiStrings.tr("Формат экрана", "Screen format") to PlayerPanelType.Scale,
        BystiStrings.tr("Статистика потока", "Stream statistics") to PlayerPanelType.Stats,
        BystiStrings.tr("Размер буфера", "Buffer size") to PlayerPanelType.Buffer,
        BystiStrings.tr("Таймер сна", "Sleep timer") to PlayerPanelType.Sleep
    )
    val trackOptions = remember(player.currentTracks, type) {
        if (type != PlayerPanelType.Audio && type != PlayerPanelType.Subtitles) emptyList()
        else player.currentTracks.groups.flatMap { group ->
            if (group.type != if (type == PlayerPanelType.Audio) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT) emptyList()
            else (0 until group.length).map { index ->
                val format = group.getTrackFormat(index)
                val raw = format.label?.takeIf { it.isNotBlank() }
                    ?: format.language?.takeIf { it.isNotBlank() }
                val label = if (raw.isNullOrBlank() || raw.equals("und", true)) {
                    if (type == PlayerPanelType.Audio) "Основная (По умолчанию)" else BystiStrings.tr("Субтитры", "Subtitles")
                } else raw
                Triple(group, index, label)
            }
        }
    }
    val qualityOptions = remember(player.currentTracks) {
        player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.flatMap { group ->
            (0 until group.length).mapNotNull { index ->
                val f = group.getTrackFormat(index)
                if (f.height > 0 && f.width > 0) Triple(group, index, f.height) else null
            }
        }.distinctBy { it.third }.sortedByDescending { it.third }
    }
    val qualityChoices = remember(qualityVariants) {
        val offered = qualityVariants
            .map { (label, url) -> VideoQuality.normalize(label) to url }
            .filter { (label, _) -> VideoQuality.isOffered(label) }
        val autos = offered.filter { it.first == VideoQuality.AUTO }
        val manual = offered.filter { it.first != VideoQuality.AUTO }
        val groupedManual = manual.groupBy { it.first }
        val choices = buildList {
            // Show every Auto mirror, but label the protocol so the user can see
            // why there are several entries and choose the one that works best.
            autos.forEachIndexed { index, (_, url) ->
                val kind = when {
                    url.contains(".m3u8", ignoreCase = true) -> "HLS"
                    url.contains(".mpd", ignoreCase = true) -> "DASH"
                    url.contains(".mp4", ignoreCase = true) -> "MP4"
                    else -> "CDN"
                }
                val sameKind = autos.count { other -> autoKind(other.second) == kind }
                val display = when {
                    autos.size == 1 -> VideoQuality.AUTO
                    sameKind > 1 -> "Авто · $kind · ${autos.indexOfFirst { it.second == url } + 1}"
                    else -> "Авто · $kind"
                }
                add(display to url)
            }
            manual.forEach { (label, url) ->
                val duplicates = groupedManual[label].orEmpty()
                val display = if (duplicates.size > 1) {
                    "$label · ${duplicates.indexOfFirst { it.second == url } + 1}"
                } else {
                    label
                }
                add(display to url)
            }
        }
        choices.distinctBy { it.second }
            .sortedWith(
                compareByDescending<Pair<String, String>> { it.first.startsWith(VideoQuality.AUTO) }
                    .thenByDescending { VideoQuality.rank(it.first.substringBefore(" ·")) }
            )
    }
    val simpleQualityChoices = remember(qualityVariants) {
        val offered = qualityVariants
            .map { (label, url) -> VideoQuality.normalize(label) to url }
            .filter { (label, _) -> VideoQuality.isOffered(label) }
        // Main menu: one clean entry per resolution. Mirrors/protocol variants
        // live in "Все форматы" for advanced users.
        listOf(
            VideoQuality.AUTO, "2160p", "1440p", "1080p", "720p", "480p", "360p", "240p", "144p"
        ).mapNotNull { label ->
            val mirrors = offered.filter { it.first == label }
            if (mirrors.isEmpty()) return@mapNotNull null
            val preferred = mirrors.firstOrNull {
                it.second.contains(".m3u8", true) || it.second.contains(".mpd", true)
            } ?: mirrors.first()
            label to preferred.second
        }
    }
    val hasAutoChoice = qualityChoices.any { it.first.startsWith(VideoQuality.AUTO) }
    val selectedSpeed = player.playbackParameters.speed
    val selectedBuffer = bufferSeconds

    BackHandler(enabled = type != PlayerPanelType.Settings) {
        onOpen(PlayerPanelType.Settings)
    }

    Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
        Column(
            Modifier.align(Alignment.CenterEnd).width(320.dp)
                .wrapContentHeight()
                .heightIn(min = 110.dp, max = 470.dp)
                .focusProperties { exit = { FocusRequester.Cancel } }
                .focusGroup()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 12.dp, horizontal = 18.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(playerPanelSurface(backgroundOverlay, accent))
                .border(1.dp, accent.copy(alpha = 0.62f), RoundedCornerShape(22.dp))
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (type != PlayerPanelType.Settings) {
                    PlayerAction("←", accent, onClick = { onOpen(PlayerPanelType.Settings) }, compact = true)
                    Spacer(Modifier.width(10.dp))
                }
                Text(title, color = PlayerText, fontSize = 20.sp, modifier = Modifier.weight(1f))
                if (type == PlayerPanelType.Settings) {
                    PlayerAction("✕", accent, onClick = onClose, compact = true)
                }
            }
            when (type) {
                PlayerPanelType.Settings -> options.forEach { (label, destination) ->
                    PlayerAction(
                        label,
                        accent,
                        onClick = { returnFocusType = destination; onOpen(destination) },
                        fill = true,
                        modifier = Modifier.focusRequester(rootFocusRequesters.getValue(destination))
                    )
                }
                PlayerPanelType.Quality -> {
                    Text(
                        BystiStrings.tr(
                            "Приоритет 1080p. При слабой сети плеер сам понижает качество и переключает поток.",
                            "1080p is the priority. On a weak network the player lowers quality and switches the stream automatically."
                        ),
                        color = Color.LightGray,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                    simpleQualityChoices.forEachIndexed { index, (label, url) ->
                        val display = if (label == VideoQuality.AUTO) BystiStrings.tr("Авто", "Auto") else label
                        PlayerAction(
                            (if (url == selectedQualityUrl) "✓  " else "") + display,
                            accent,
                            onClick = { onSelectQuality(url); onClose() },
                            fill = true,
                            modifier = if (index == 0) Modifier.focusRequester(panelFocusRequester) else Modifier
                        )
                    }
                    if (!hasAutoChoice) {
                        PlayerAction(
                            BystiStrings.tr("Авто (по сети)", "Auto (network)"),
                            accent,
                            onClick = {
                                selector.setParameters(
                                    selector.buildUponParameters()
                                        .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                        .clearVideoSizeConstraints()
                                        .setMaxVideoSize(3840, 2160).build()
                                )
                                onClose()
                            },
                            fill = true
                        )
                    }
                    if (simpleQualityChoices.isEmpty()) {
                        Text(
                            BystiStrings.tr(
                                "Варианты качества появятся после загрузки дорожек.",
                                "Quality options will appear after the tracks load."
                            ),
                            color = Color.LightGray
                        )
                    }
                }
                PlayerPanelType.Audio, PlayerPanelType.Subtitles -> {
                    if (trackOptions.isEmpty()) Text(
                        BystiStrings.tr("Доступные дорожки не найдены.", "No available tracks found."),
                        color = Color.LightGray
                    )
                    trackOptions.forEachIndexed { optionIndex, (group, index, label) ->
                        val selected = group.isTrackSelected(index)
                        PlayerAction(
                            (if (selected) "✓  " else "") + label,
                            accent,
                            onClick = {
                                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                    .setTrackTypeDisabled(group.type, false)
                                    .clearOverridesOfType(group.type)
                                    .addOverride(TrackSelectionOverride(group.mediaTrackGroup, listOf(index))).build()
                                val trackKey = PlayerTrackPreference.key(group.getTrackFormat(index))
                                if (type == PlayerPanelType.Audio) {
                                    playerPreferences.saveAudioTrack(trackKey, authorKey)
                                } else {
                                    playerPreferences.saveSubtitle(trackKey, authorKey)
                                }
                                onClose()
                            },
                            fill = true,
                            modifier = if (optionIndex == 0) Modifier.focusRequester(panelFocusRequester) else Modifier
                        )
                    }
                    if (type == PlayerPanelType.Subtitles) {
                        val disabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
                        PlayerAction(
                            (if (disabled) "✓  " else "") + BystiStrings.tr("Отключить субтитры", "Disable subtitles"),
                            accent,
                            onClick = {
                                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).clearOverridesOfType(C.TRACK_TYPE_TEXT).build()
                                playerPreferences.saveSubtitle("off", authorKey)
                                onClose()
                            },
                            fill = true,
                            modifier = if (trackOptions.isEmpty()) Modifier.focusRequester(panelFocusRequester) else Modifier
                        )
                    }
                }
                PlayerPanelType.Speed -> speeds.forEachIndexed { index, speed ->
                    val selected = kotlin.math.abs(selectedSpeed - speed) < 0.01f
                    PlayerAction(
                        (if (selected) "✓  " else "") + speedLabels[index],
                        accent,
                        onClick = {
                            player.setPlaybackSpeed(speed)
                            playerPreferences.saveSpeed(speed, authorKey)
                            onClose()
                        },
                        fill = true,
                        modifier = if (index == 0) Modifier.focusRequester(panelFocusRequester) else Modifier
                    )
                }
                PlayerPanelType.SeekStep -> listOf(5, 10, 15, 30).forEachIndexed { index, seconds ->
                    PlayerAction(
                        (if (seconds == seekStepSeconds) "✓  " else "") + "± $seconds секунд",
                        accent,
                        onClick = { onSelectSeekStep(seconds); onClose() },
                        fill = true,
                        modifier = if (index == 0) Modifier.focusRequester(panelFocusRequester) else Modifier
                    )
                }
                PlayerPanelType.EndAction -> listOf(
                    "next" to BystiStrings.tr("Следующее видео", "Next video"),
                    "stop" to BystiStrings.tr("Остановить на последнем кадре", "Stop on last frame"),
                    "repeat" to BystiStrings.tr("Повторить видео", "Repeat video"),
                    "close" to BystiStrings.tr("Закрыть плеер", "Close player")
                ).forEachIndexed { index, (id, label) ->
                    PlayerAction(
                        (if (endAction == id) "✓  " else "") + label,
                        accent,
                        onClick = {
                            onSelectEndAction(id)
                            onClose()
                        },
                        fill = true,
                        modifier = if (index == 0) Modifier.focusRequester(panelFocusRequester) else Modifier
                    )
                }
                PlayerPanelType.NavAction -> listOf(
                    "video" to BystiStrings.tr("Переключать видео", "Switch video"),
                    "seek" to BystiStrings.tr("Перематывать ± шаг", "Seek ± step")
                ).forEachIndexed { index, (id, label) ->
                    PlayerAction(
                        (if (navAction == id) "✓  " else "") + label,
                        accent,
                        onClick = {
                            onSelectNavAction(id)
                            onClose()
                        },
                        fill = true,
                        modifier = if (index == 0) Modifier.focusRequester(panelFocusRequester) else Modifier
                    )
                }
                PlayerPanelType.Sleep -> {
                    val sleepStatus = when (val m = sleepTimerMinutes) {
                        null -> BystiStrings.tr("Таймер выключен", "Timer off")
                        -1 -> BystiStrings.tr("Активен: до конца текущего видео", "Active: until end of video")
                        else -> BystiStrings.tr("Активен: через $m мин.", "Active: in $m min")
                    }
                    Text(
                        sleepStatus,
                        color = Color.LightGray,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    listOf(15, 30, 45, 60, 90).forEachIndexed { index, minutes ->
                        PlayerAction(
                            BystiStrings.tr("$minutes минут", "$minutes min"),
                            accent,
                            onClick = { onSetSleepTimer(minutes) },
                            fill = true,
                            modifier = if (index == 0) Modifier.focusRequester(panelFocusRequester) else Modifier
                        )
                    }
                    PlayerAction(
                        BystiStrings.tr("До конца текущего видео", "Until end of video"),
                        accent,
                        onClick = { onSetSleepTimer(-1) },
                        fill = true,
                        modifier = Modifier
                    )
                    PlayerAction(
                        BystiStrings.tr("Отменить таймер", "Cancel timer"),
                        accent,
                        onClick = { onSetSleepTimer(0) },
                        fill = true
                    )
                }
                PlayerPanelType.Scale -> listOf(
                    "fit" to BystiStrings.tr("Вписать в экран", "Fit to screen"),
                    "fill" to BystiStrings.tr("Растянуть на весь экран", "Stretch to fill"),
                    "zoom" to BystiStrings.tr("Заполнить с обрезкой краёв", "Crop to fill")
                ).forEachIndexed { index, (mode, label) ->
                    PlayerAction(
                        (if (scaleMode == mode) "✓  " else "") + label,
                        accent,
                        onClick = { onSelectScale(mode); onClose() },
                        fill = true,
                        modifier = if (index == 0) Modifier.focusRequester(panelFocusRequester) else Modifier
                    )
                }
                PlayerPanelType.Stats -> {
                    val clipboard = LocalClipboardManager.current
                    Text(
                        statsText,
                        color = PlayerText,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    PlayerAction(
                        BystiStrings.tr("Копировать", "Copy"),
                        accent,
                        onClick = { clipboard.setText(AnnotatedString(statsText)) },
                        fill = true,
                        modifier = Modifier.focusRequester(panelFocusRequester)
                    )
                    PlayerAction(
                        BystiStrings.tr("Закрыть", "Close"),
                        accent,
                        onClick = onClose,
                        fill = true
                    )
                }
                PlayerPanelType.Buffer -> listOf(20, 30, 50).forEachIndexed { index, seconds ->
                    val selected = selectedBuffer == seconds
                    val label = BystiStrings.tr(
                        "${if (seconds == 20) "Минимальный" else if (seconds == 30) "Стандартный" else "Увеличенный"} — $seconds секунд",
                        "${if (seconds == 20) "Minimum" else if (seconds == 30) "Standard" else "Increased"} — $seconds seconds"
                    )
                    PlayerAction(
                        (if (selected) "✓  " else "") + label,
                        accent,
                        onClick = { playerPreferences.saveBufferSeconds(seconds); onClose() },
                        fill = true,
                        modifier = if (index == 0) Modifier.focusRequester(panelFocusRequester) else Modifier
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberNetworkState(): Boolean {
    val context = LocalContext.current
    var online by remember { mutableStateOf(isNetworkOnline(context)) }
    DisposableEffect(context) {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (manager == null) {
            onDispose { }
        } else {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    online = isNetworkOnline(context)
                }

                override fun onLost(network: Network) {
                    online = isNetworkOnline(context)
                }
            }
            runCatching {
                manager.registerNetworkCallback(
                    android.net.NetworkRequest.Builder()
                        .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .build(),
                    callback
                )
            }
            onDispose { runCatching { manager.unregisterNetworkCallback(callback) } }
        }
    }
    return online
}

private fun isNetworkOnline(context: Context): Boolean {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

@Composable
private fun ThinSeekBar(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    stepMs: Long,
    accent: Color,
    focused: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val bufferedFraction = (bufferedMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(24.dp)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || durationMs <= 0L) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        onSeek((positionMs - stepMs).coerceAtLeast(0L)); true
                    }
                    Key.DirectionRight -> {
                        onSeek((positionMs + stepMs).coerceAtMost(durationMs)); true
                    }
                    else -> false
                }
            }
    ) {
        val centerY = size.height / 2f
        val track = 2.5.dp.toPx()
        val radius = CornerRadius(track / 2f)
        drawRoundRect(
            color = Color.White.copy(alpha = 0.14f),
            topLeft = Offset(0f, centerY - track / 2f),
            size = Size(size.width, track),
            cornerRadius = radius
        )
        if (bufferedFraction > 0f) {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset(0f, centerY - track / 2f),
                size = Size(size.width * bufferedFraction, track),
                cornerRadius = radius
            )
        }
        drawRoundRect(
            color = accent,
            topLeft = Offset(0f, centerY - track / 2f),
            size = Size(size.width * fraction, track),
            cornerRadius = radius
        )
        val knobX = (size.width * fraction).coerceIn(7.dp.toPx(), size.width - 7.dp.toPx())
        if (focused) {
            drawCircle(accent.copy(alpha = 0.22f), 9.dp.toPx(), Offset(knobX, centerY))
        }
        drawCircle(Color.White, 4.5.dp.toPx(), Offset(knobX, centerY))
        if (focused) {
            drawCircle(accent, 6.5.dp.toPx(), Offset(knobX, centerY), style = Stroke(1.5.dp.toPx()))
        }
    }
}

@Composable
private fun PlayerIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: BystiIcon? = null,
    text: String? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 44.dp
) {
    var focused by remember { mutableStateOf(false) }
    val shape = CircleShape
    val tint = when {
        !enabled -> BystiColors.TextDisabled
        focused -> BystiColors.TextPrimary
        primary -> BystiColors.AccentHover
        else -> Color.White.copy(alpha = 0.92f)
    }
    Box(
        modifier = modifier
            .size(size)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(
                when {
                    !enabled -> Color.Black.copy(alpha = 0.22f)
                    focused -> BystiColors.SurfaceElevated
                    primary -> BystiColors.Accent.copy(alpha = 0.14f)
                    else -> Color.Black.copy(alpha = 0.38f)
                }
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    !enabled -> Color.White.copy(alpha = 0.06f)
                    focused -> BystiColors.TextPrimary
                    primary -> BystiColors.Accent.copy(alpha = 0.55f)
                    else -> Color.White.copy(alpha = 0.14f)
                },
                shape = shape
            )
            .clickable(
                enabled = enabled,
                role = Role.Button,
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            BystiIconView(
                icon = icon,
                tint = tint,
                modifier = Modifier.size(if (size > 50.dp) 24.dp else 19.dp)
            )
        } else {
            Text(
                text = text.orEmpty(),
                color = tint,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PlayerAction(
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    fill: Boolean = false,
    compact: Boolean = false
) {
    BoostyGlassButton(
        text = label,
        onClick = onClick,
        modifier = modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier),
        accent = accent,
        radius = if (large) 15.dp else 10.dp,
        textSize = if (large) 17.sp else if (compact) 13.sp else 15.sp,
        textColor = Color.White,
        surfaceAlpha = if (large) 0.22f else 0.14f,
        minimumHeight = if (large) 48.dp else if (compact) 32.dp else 42.dp,
        contentAlignment = Alignment.Center
    )
}

private fun playerPanelSurface(overlay: String, accent: Color): Color {
    val base = when (overlay) {
        "light" -> Color(0xEDEFEFF2)
        "transparent" -> Color(0xB9000000)
        "pantone_very_peri" -> Color(0xD92C2D4A)
        "pantone_peach_fuzz" -> Color(0xD94C352E)
        "pantone_classic_blue" -> Color(0xD91A2C43)
        "pantone_amazon" -> Color(0xD91D382C)
        "pantone_chili_pepper" -> Color(0xD9412029)
        else -> Color(0xE612151C)
    }
    return accent.copy(alpha = 0.045f).compositeOver(base)
}

private fun formatPlayerTime(milliseconds: Long): String {
    val seconds = (milliseconds.coerceAtLeast(0L) / 1_000L)
    val hours = seconds / 3_600
    val minutes = (seconds % 3_600) / 60
    val remainder = seconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, remainder)
    else "%d:%02d".format(minutes, remainder)
}
