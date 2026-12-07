@file:Suppress("UnsafeOptInUsageError")

package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

class VideoPreviewActivity : ComponentActivity() {
    private val authorIo = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var authorVideos by mutableStateOf<List<BoostyApiClient.Video>>(emptyList())
    private var authorTags by mutableStateOf<List<BoostyApiClient.Tag>>(emptyList())
    private var authorLoading by mutableStateOf(false)
    private var authorLoadingMore by mutableStateOf(false)
    private var authorHasNext by mutableStateOf(false)
    private var authorNextOffset by mutableStateOf<String?>(null)
    private var selectedTagId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val settings = SettingsRepository(this)
        val accent = settings.accentColor(android.graphics.Color.rgb(255, 92, 0))
        window.decorView.background = BoostyBackgroundDrawable(this, settings.backgroundStyle(), accent)
        val blog = intent.getStringExtra(EXTRA_BLOG).orEmpty()
        val postId = intent.getStringExtra(EXTRA_POST_ID).orEmpty()
        val currentVideo = VideoLaunch.videoFromIntent(intent)
        loadAuthorVideos(blog, null, null, append = false)
        setContent {
            BystiTheme {
                VideoPreviewScreen(
                    title = intent.getStringExtra(NativePlayerActivity.EXTRA_MEDIA_TITLE).orEmpty().ifBlank { BystiStrings.tr("Видео", "Video") },
                    creator = intent.getStringExtra(EXTRA_CREATOR).orEmpty(),
                    description = intent.getStringExtra(EXTRA_DESCRIPTION).orEmpty(),
                    preview = intent.getStringExtra(EXTRA_PREVIEW),
                    blog = blog,
                    postId = postId,
                    video = currentVideo,
                    accent = BystiColors.Accent,
                    authorVideos = authorVideos,
                    authorTags = authorTags,
                    authorLoading = authorLoading,
                    authorLoadingMore = authorLoadingMore,
                    authorHasNext = authorHasNext,
                    selectedTagId = selectedTagId,
                    onBack = { finish() },
                    onCatalog = { finish() },
                    onPlay = { positionMs -> startPlayback(settings, positionMs) },
                    onPlayAuthorVideo = { video ->
                        val resume = WatchProgressRepository.get(this).get(video.id)?.positionMs ?: 0L
                        VideoLaunch.play(this, video, resume, authorVideos)
                    },
                    onTagSelected = { tag ->
                        selectedTagId = tag?.id
                        loadAuthorVideos(blog, tag?.id, null, append = false)
                    },
                    onLoadMoreAuthorVideos = {
                        loadAuthorVideos(blog, selectedTagId, authorNextOffset, append = true)
                    }
                )
            }
        }
    }

    private fun loadAuthorVideos(
        blog: String,
        tagId: String?,
        offset: String?,
        append: Boolean
    ) {
        if (blog.isBlank()) return
        if (append) authorLoadingMore = true else authorLoading = true
        authorIo.execute {
            val api = BoostyApiClient(this)
            // The preview only needs a compact strip; loading the full author
            // archive (up to 250 items) blocked the TV UI for seconds.
            val page = runCatching {
                if (tagId.isNullOrBlank()) {
                    api.postsPage(blog, offset, limit = 24)
                } else {
                    api.taggedPostsPage(blog, tagId, offset, limit = 24)
                }
            }.getOrNull()
            val tags = if (authorTags.isEmpty()) {
                runCatching { api.blogTags(blog) }.getOrDefault(emptyList())
            } else {
                authorTags
            }
            runOnUiThread {
                if (page != null) {
                    val merged = if (append) {
                        (authorVideos + page.items).distinctBy { it.id }
                    } else {
                        page.items
                    }.take(5_000)
                    authorVideos = merged
                    authorNextOffset = page.nextOffset
                    authorHasNext = page.hasNext && merged.size < 5_000
                }
                authorTags = tags
                authorLoading = false
                authorLoadingMore = false
            }
        }
    }

    override fun onDestroy() {
        authorIo.shutdownNow()
        super.onDestroy()
    }

    private fun startPlayback(settings: SettingsRepository, startPositionMs: Long = 0L) {
        val url = intent.getStringExtra(NativePlayerActivity.EXTRA_STREAM_URL)
        if (url.isNullOrBlank() || runCatching { Uri.parse(url).let { it.scheme == "https" && !it.host.isNullOrBlank() && it.userInfo == null } }.getOrDefault(false).not()) {
            android.widget.Toast.makeText(this, BystiStrings.tr("Видео недоступно для воспроизведения", "Video is unavailable"), android.widget.Toast.LENGTH_LONG).show()
            return
        }
        if (settings.useExternalPlayer()) {
            val external = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*")
            try {
                val pkg = settings.externalPlayerPackage()
                if (pkg.isNullOrBlank()) startActivity(Intent.createChooser(external, BystiStrings.tr("Выберите видеоплеер", "Choose a video player")))
                else startActivity(external.setPackage(pkg))
            } catch (_: Exception) {
                startActivity(Intent.createChooser(external, BystiStrings.tr("Выберите видеоплеер", "Choose a video player")))
            }
        } else {
            val launchIntent = Intent(this, NativePlayerActivity::class.java).putExtras(intent)
                .putExtra(NativePlayerActivity.EXTRA_START_POSITION, startPositionMs.coerceAtLeast(0L))
            startActivity(launchIntent)
        }
    }

    companion object {
        const val EXTRA_BLOG = "tv.boosty.app.extra.PREVIEW_BLOG"
        const val EXTRA_POST_ID = "tv.boosty.app.extra.PREVIEW_POST_ID"
        const val EXTRA_CREATOR = "tv.boosty.app.extra.PREVIEW_CREATOR"
        const val EXTRA_DESCRIPTION = "tv.boosty.app.extra.PREVIEW_DESCRIPTION"
        const val EXTRA_PREVIEW = "tv.boosty.app.extra.PREVIEW_IMAGE"

        fun createIntent(
            context: android.content.Context,
            playerIntent: Intent,
            blog: String,
            postId: String,
            creator: String,
            description: String,
            preview: String?
        ): Intent = Intent(context, VideoPreviewActivity::class.java).putExtras(playerIntent)
            .putExtra(EXTRA_BLOG, blog)
            .putExtra(EXTRA_POST_ID, postId)
            .putExtra(EXTRA_CREATOR, creator).putExtra(EXTRA_DESCRIPTION, description)
            .putExtra(EXTRA_PREVIEW, preview)
    }
}

@Composable
private fun VideoPreviewScreen(
    title: String,
    creator: String,
    description: String,
    preview: String?,
    blog: String,
    postId: String,
    video: BoostyApiClient.Video?,
    accent: Color,
    authorVideos: List<BoostyApiClient.Video>,
    authorTags: List<BoostyApiClient.Tag>,
    authorLoading: Boolean,
    authorLoadingMore: Boolean,
    authorHasNext: Boolean,
    selectedTagId: String?,
    onBack: () -> Unit,
    onCatalog: () -> Unit,
    onPlay: (Long) -> Unit,
    onPlayAuthorVideo: (BoostyApiClient.Video) -> Unit,
    onTagSelected: (BoostyApiClient.Tag?) -> Unit,
    onLoadMoreAuthorVideos: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val watchRepository = remember(context) { WatchProgressRepository.get(context) }
    val watchRecords by watchRepository.progress.collectAsStateWithLifecycle()
    val libraryRepository = remember(context) { PersonalLibraryRepository.get(context) }
    var isLater by remember(video?.id) {
        mutableStateOf(video?.let { libraryRepository.isWatchLater(it.id) } == true)
    }
    var isFavorite by remember(video?.id) {
        mutableStateOf(video?.let { libraryRepository.isFavorite(it.id) } == true)
    }
    var isMarkedWatched by remember(video?.id) {
        mutableStateOf(video?.let { libraryRepository.isMarkedWatched(it.id) } == true)
    }
    var addedToQueue by remember(video?.id) {
        mutableStateOf(video?.let { v -> libraryRepository.isInQueue(v.id) } == true)
    }
    var showTitleSearch by remember { mutableStateOf(false) }
    var showTags by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    var showActions by remember { mutableStateOf(false) }
    var titleQuery by remember { mutableStateOf("") }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val searchFocus = remember { FocusRequester() }
    BackHandler {
        when {
            showActions -> showActions = false
            showComments -> showComments = false
            else -> onBack()
        }
    }
    val filteredVideos = remember(authorVideos, titleQuery) {
        val query = titleQuery.trim()
        if (query.isEmpty()) authorVideos
        else authorVideos.filter { it.displayTitle().contains(query, ignoreCase = true) }
    }
    androidx.compose.runtime.LaunchedEffect(showTitleSearch) {
        if (showTitleSearch) {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            runCatching { searchFocus.requestFocus() }
        }
    }

    val streamUrl = remember(video?.id) { video?.let { VideoStreamSelector.preferredUrl(it) ?: it.streamUrl } }
    val inlineContext = LocalContext.current
    val savedResumePositionMs = remember(video?.id, watchRecords) {
        video?.id?.let { id -> watchRecords[id]?.takeIf { !it.completed && it.positionMs >= 30_000L }?.positionMs } ?: 0L
    }
    // The preview player is created only when the user actually starts playback.
    // Building and preparing an ExoPlayer for every opened preview costs CPU and
    // network on 1 GB TV sticks even when the user only reads the description.
    var inlinePlayer by remember(streamUrl) { mutableStateOf<ExoPlayer?>(null) }
    fun ensureInlinePlayer(): ExoPlayer? {
        inlinePlayer?.let { return it }
        val url = streamUrl?.takeIf { it.startsWith("https://") } ?: return null
        val created = ExoPlayer.Builder(inlineContext).setMediaSourceFactory(
            DefaultMediaSourceFactory(
                DefaultHttpDataSource.Factory()
                    .setUserAgent("BoostyTV/0.3 AndroidTV")
                    .setDefaultRequestProperties(mapOf("Referer" to "https://boosty.to/${video?.blogUrl.orEmpty()}/"))
                    .setConnectTimeoutMs(8_000)
                    .setReadTimeoutMs(15_000)
                    .setAllowCrossProtocolRedirects(false)
            )
        ).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = false
        }
        inlinePlayer = created
        return created
    }
    var inlineStarted by remember(streamUrl) { mutableStateOf(false) }
    var inlinePlaying by remember(streamUrl) { mutableStateOf(false) }
    DisposableEffect(inlinePlayer) {
        val currentPlayer = inlinePlayer
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { inlinePlaying = isPlaying }
        }
        currentPlayer?.addListener(listener)
        onDispose {
            currentPlayer?.removeListener(listener)
            currentPlayer?.release()
        }
    }

    val commentsVm: CommentsViewModel? = if (blog.isNotBlank() && postId.isNotBlank()) viewModel(
        key = "preview-inline-comments-$blog-$postId",
        factory = CommentsViewModelFactory(DefaultCatalogRepository(BoostyApiClient(inlineContext.applicationContext)), blog, postId)
    ) else null
    val inlineCommentsState = commentsVm?.uiState?.collectAsStateWithLifecycle()?.value
    val latestComments = remember(inlineCommentsState?.comments) {
        inlineCommentsState?.comments.orEmpty().takeLast(2)
    }

    Box(Modifier.fillMaxSize()) {
    Row(
        Modifier.fillMaxSize().padding(horizontal = BystiDimens.ContentPadding, vertical = 16.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Column(
            Modifier
                .weight(0.40f)
                .fillMaxHeight()
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black)
            ) {
                if (inlinePlayer != null && inlineStarted) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                isFocusable = false
                                isFocusableInTouchMode = false
                                setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                                player = inlinePlayer
                            }
                        },
                        update = { view ->
                            view.player = inlinePlayer
                            view.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    BystiArtwork(
                        url = preview,
                        modifier = Modifier.fillMaxSize(),
                        maxWidth = 960,
                        maxHeight = 540
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val showResumeChoice = streamUrl?.startsWith("https://") == true &&
                        !inlineStarted && savedResumePositionMs >= 30_000L
                    val fullscreenButton = @Composable { buttonModifier: Modifier ->
                        BystiPillButton(
                            BystiStrings.tr("На весь экран", "Fullscreen"),
                            onClick = {
                                val pos = when {
                                    inlineStarted -> inlinePlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
                                    savedResumePositionMs >= 30_000L -> savedResumePositionMs
                                    else -> 0L
                                }
                                inlinePlayer?.pause()
                                onPlay(pos)
                            },
                            accent = accent,
                            enabled = streamUrl?.startsWith("https://") == true,
                            modifier = buttonModifier,
                            dense = true
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        if (showResumeChoice) {
                            BystiPillButton(
                                BystiStrings.tr("Продолжить", "Continue"),
                                onClick = {
                                    val player = ensureInlinePlayer() ?: return@BystiPillButton
                                    inlineStarted = true
                                    player.seekTo(savedResumePositionMs)
                                    player.playWhenReady = true
                                },
                                accent = accent,
                                primary = true,
                                icon = BystiIcon.Play,
                                modifier = Modifier.weight(1.4f),
                                dense = true
                            )
                        } else {
                            BystiPillButton(
                                when {
                                    streamUrl?.startsWith("https://") != true -> BystiStrings.tr("Недоступно", "Unavailable")
                                    !inlineStarted || !inlinePlaying -> BystiStrings.tr("Включить", "Play")
                                    else -> BystiStrings.tr("Пауза", "Pause")
                                },
                                onClick = {
                                    val player = ensureInlinePlayer() ?: return@BystiPillButton
                                    if (!inlineStarted) {
                                        inlineStarted = true
                                        player.playWhenReady = true
                                    } else if (player.isPlaying) {
                                        player.pause()
                                    } else {
                                        player.play()
                                    }
                                },
                                accent = accent,
                                primary = true,
                                icon = if (inlinePlaying) BystiIcon.Pause else BystiIcon.Play,
                                enabled = streamUrl?.startsWith("https://") == true,
                                modifier = Modifier.weight(1.4f),
                                dense = true
                            )
                        }
                        fullscreenButton(Modifier.weight(1f))
                    }
                }
            }

            Text(
                BystiStrings.tr("Последние комментарии", "Latest comments"),
                color = BystiColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            when {
                blog.isBlank() || postId.isBlank() -> Text(
                    BystiStrings.tr("Комментарии недоступны", "Comments unavailable"),
                    color = BystiColors.TextSecondary,
                    fontSize = 12.sp
                )
                inlineCommentsState == null || inlineCommentsState.isLoading -> Text(
                    BystiStrings.tr("Загружаем…", "Loading…"),
                    color = BystiColors.TextSecondary,
                    fontSize = 12.sp
                )
                latestComments.isEmpty() -> Text(
                    BystiStrings.tr("Комментариев пока нет", "No comments yet"),
                    color = BystiColors.TextSecondary,
                    fontSize = 12.sp
                )
                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    latestComments.forEach { comment ->
                        PreviewInlineCommentCard(comment = comment)
                    }
                }
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(top = 4.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BystiChip(
                    text = BystiStrings.tr("Предпросмотр", "Preview"),
                    background = BystiColors.Accent.copy(alpha = 0.16f),
                    textColor = BystiColors.Accent
                )
                Spacer(Modifier.weight(1f))
                BystiPillButton(BystiStrings.tr("Назад", "Back"), onBack, accent = accent, icon = BystiIcon.Back)
            }

            Text(
                title,
                color = BystiColors.TextPrimary,
                fontSize = 26.sp,
                lineHeight = 31.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (creator.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val authorPreview = authorVideos.firstOrNull()?.preview
                    if (!authorPreview.isNullOrBlank()) {
                        CatalogImage(
                            authorPreview,
                            Modifier.size(38.dp).clip(androidx.compose.foundation.shape.CircleShape),
                            maxWidth = 256,
                            maxHeight = 256
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                creator.firstOrNull()?.uppercase() ?: "A",
                                color = accent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(creator, color = BystiColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (authorVideos.isNotEmpty()) BystiStrings.tr("${authorVideos.size} видео автора", "${authorVideos.size} author videos") else BystiStrings.tr(BystiStrings.tr("Видео автора", "Author videos"), "Author videos"),
                            color = BystiColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            if (description.isNotBlank()) {
                Text(
                    description,
                    color = BystiColors.TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val resumable = !inlineStarted && savedResumePositionMs >= 30_000L
                BystiPillButton(
                    if (resumable) BystiStrings.tr("Продолжить ${formatPreviewTimeMs(savedResumePositionMs)}", "Continue ${formatPreviewTimeMs(savedResumePositionMs)}")
                    else BystiStrings.tr("Смотреть", "Watch"),
                    onClick = {
                        val pos = when {
                            inlineStarted -> inlinePlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
                            resumable -> savedResumePositionMs
                            else -> 0L
                        }
                        inlinePlayer?.pause()
                        onPlay(pos)
                    },
                    modifier = Modifier.weight(1.5f),
                    accent = accent, primary = true, icon = BystiIcon.Play
                )
                BystiPillButton(
                    BystiStrings.tr("Комментарии", "Comments"),
                    onClick = { showComments = true },
                    modifier = Modifier.weight(1f),
                    accent = accent,
                    icon = BystiIcon.Chat,
                    enabled = blog.isNotBlank() && postId.isNotBlank()
                )
                BystiPillButton(
                    BystiStrings.tr("Ещё", "More"),
                    onClick = { showActions = true },
                    modifier = Modifier.weight(0.65f),
                    accent = accent,
                    icon = BystiIcon.Info,
                    enabled = video != null
                )
            }

            Spacer(Modifier.height(4.dp))
            BystiSectionHeader(title = BystiStrings.tr("Видео автора", "Author videos"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BystiPillButton(
                    BystiStrings.tr("По названию", "By title"),
                    onClick = {
                        showTitleSearch = !showTitleSearch
                        if (!showTitleSearch) {
                            titleQuery = ""
                            keyboard?.hide()
                        }
                    },
                    accent = accent,
                    primary = showTitleSearch,
                    icon = BystiIcon.Search
                )
                BystiPillButton(
                    BystiStrings.tr("По тегам", "By tags"),
                    onClick = { showTags = !showTags },
                    accent = accent,
                    primary = showTags,
                    icon = BystiIcon.Catalog,
                    enabled = authorTags.isNotEmpty()
                )
            }

            if (showTitleSearch) {
                OutlinedTextField(
                    value = titleQuery,
                    onValueChange = { titleQuery = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    label = { Text(BystiStrings.tr("Поиск по названию видео", "Search videos by title")) },
                    placeholder = { Text(BystiStrings.tr("Введите часть названия", "Enter part of the title")) }
                )
            }

            if (showTags && authorTags.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "all-tags") {
                        BystiPillButton(
                            BystiStrings.tr("Все", "All"),
                            onClick = { onTagSelected(null) },
                            accent = accent,
                            primary = selectedTagId == null
                        )
                    }
                    items(authorTags, key = { it.id }) { tag ->
                        BystiPillButton(
                            "#${tag.title}",
                            onClick = { onTagSelected(tag) },
                            accent = accent,
                            primary = selectedTagId == tag.id
                        )
                    }
                }
            }

            when {
                authorLoading -> BystiLoadingState(BystiStrings.tr("Загружаем видео автора…", "Loading author videos…"), modifier = Modifier.height(100.dp))
                filteredVideos.isEmpty() -> Text(
                    if (titleQuery.isNotBlank()) BystiStrings.tr("По названию «$titleQuery» ничего не найдено.", "No videos found for “$titleQuery”.")
                    else BystiStrings.tr("У автора пока нет других видео.", "This author has no other videos yet."),
                    color = BystiColors.TextSecondary,
                    fontSize = 13.sp
                )
                else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(filteredVideos, key = { it.id }) { video ->
                            val record = watchRecords[video.id]
                            val fraction = when {
                                record == null -> null
                                record.completed -> 1f
                                record.durationMs > 0L -> record.positionMs.toFloat() / record.durationMs
                                else -> null
                            }
                            BystiMediaCard(
                                title = video.displayTitle(),
                                subtitle = listOfNotNull(
                                    video.creator.takeIf { it.isNotBlank() },
                                    formatPreviewDate(video.date)
                                ).joinToString(" · "),
                                imageUrl = video.preview,
                                accent = accent,
                                width = 180.dp,
                                duration = video.duration?.takeIf { it > 0 }?.let(::formatPreviewDuration),
                                badge = if (record?.completed == true) BystiStrings.tr("ПРОСМОТРЕНО", "WATCHED") else null,
                                progress = fraction,
                                onClick = { onPlayAuthorVideo(video) }
                            )
                        }
                    }
                    if (authorHasNext) {
                        BystiPillButton(
                            BystiStrings.tr("Ещё видео", "More videos"),
                            onClick = onLoadMoreAuthorVideos,
                            accent = accent,
                            enabled = !authorLoadingMore,
                            icon = BystiIcon.Refresh
                        )
                    }
                }
            }
        }
    }
    if (showActions) {
        AlertDialog(
            onDismissRequest = { showActions = false },
            title = { Text(BystiStrings.tr("Действия с видео", "Video actions")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BystiPillButton(
                        BystiStrings.tr("Позже", "Watch later"),
                        onClick = {
                            video?.let { isLater = libraryRepository.toggleWatchLater(it) }
                            showActions = false
                        },
                        accent = accent,
                        primary = isLater,
                        enabled = video != null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    BystiPillButton(
                        BystiStrings.tr("Избранное", "Favorites"),
                        onClick = {
                            video?.let { isFavorite = libraryRepository.toggleFavorite(it) }
                            showActions = false
                        },
                        accent = accent,
                        primary = isFavorite,
                        enabled = video != null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    BystiPillButton(
                        if (addedToQueue) BystiStrings.tr("В очереди", "In queue")
                        else BystiStrings.tr("В очередь", "Add to queue"),
                        onClick = {
                            video?.let {
                                if (!addedToQueue) {
                                    libraryRepository.appendToQueue(it)
                                    addedToQueue = true
                                }
                            }
                            showActions = false
                        },
                        accent = accent,
                        primary = addedToQueue,
                        enabled = video != null && streamUrl?.startsWith("https://") == true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    BystiPillButton(
                        BystiStrings.tr("Отметить просмотренным", "Mark as watched"),
                        onClick = {
                            video?.let {
                                isMarkedWatched = !isMarkedWatched
                                libraryRepository.setMarkedWatched(it.id, isMarkedWatched)
                            }
                            showActions = false
                        },
                        accent = accent,
                        primary = isMarkedWatched,
                        enabled = video != null,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showActions = false }) { Text(BystiStrings.tr("Закрыть", "Close")) }
            }
        )
    }

    if (showComments && blog.isNotBlank() && postId.isNotBlank()) {
        FullScreenComments(
            blog = blog,
            postId = postId,
            title = title,
            accent = accent,
            onClose = { showComments = false }
        )
    }
    }
}

@Composable
private fun FullScreenComments(
    blog: String,
    postId: String,
    title: String,
    accent: Color,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val context = androidx.compose.ui.platform.LocalContext.current
    val vm: CommentsViewModel = viewModel(
        key = "preview-comments-$blog-$postId",
        factory = CommentsViewModelFactory(DefaultCatalogRepository(BoostyApiClient(context.applicationContext)), blog, postId)
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    val closeFocus = remember { FocusRequester() }
    val firstCommentFocus = remember { FocusRequester() }

    Box(
        Modifier
            .fillMaxSize()
            .background(BystiColors.Background)
            .padding(horizontal = BystiDimens.ContentPadding, vertical = 16.dp)
            .focusGroup()
    ) {
        Column(Modifier.fillMaxSize()) {
            BystiPageHeader(
                title = BystiStrings.tr("Комментарии", "Comments"),
                subtitle = title,
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BystiPillButton(BystiStrings.tr("Обновить", "Refresh"), { vm.refresh() }, accent = accent, icon = BystiIcon.Refresh)
                        BystiPillButton(
                            BystiStrings.tr("Назад", "Back"),
                            onClose,
                            accent = accent,
                            icon = BystiIcon.Back,
                            modifier = Modifier.focusRequester(closeFocus)
                        )
                    }
                }
            )
            Spacer(Modifier.height(10.dp))
            when {
                state.isLoading && state.comments.isEmpty() -> BystiLoadingState(BystiStrings.tr("Загружаем комментарии…", "Loading comments…"))
                state.error != null && state.comments.isEmpty() -> BystiMessageState(
                    title = BystiStrings.tr("Не удалось загрузить комментарии", "Could not load comments"),
                    message = state.error.orEmpty(),
                    actionText = BystiStrings.tr("Повторить", "Retry"),
                    onAction = { vm.refresh() }
                )
                state.comments.isEmpty() -> BystiMessageState(
                    title = BystiStrings.tr("Комментариев пока нет", "No comments yet"),
                    message = BystiStrings.tr("К этой публикации ещё не оставили комментарии.", "No one has commented on this post yet.")
                )
                else -> {
                    LaunchedEffect(state.comments.firstOrNull()?.id) {
                        delay(120)
                        runCatching { firstCommentFocus.requestFocus() }
                            .onFailure { runCatching { closeFocus.requestFocus() } }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 20.dp)
                    ) {
                        itemsIndexed(state.comments, key = { _, c -> c.id }) { index, comment ->
                            CommentCard(
                                comment = comment,
                                accent = accent,
                                modifier = if (index == 0) Modifier.focusRequester(firstCommentFocus) else Modifier
                            )
                        }
                        if (state.error != null) {
                            item {
                                Text(state.error.orEmpty(), color = BystiColors.Warning, fontSize = 13.sp)
                            }
                        }
                        if (state.hasNext) {
                            item {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    BystiPillButton(
                                        if (state.isLoadingMore) BystiStrings.tr("Загружаем…", "Loading…") else BystiStrings.tr("Показать ещё", "Show more"),
                                        { vm.loadNextPage() },
                                        accent = accent,
                                        enabled = !state.isLoadingMore
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentCard(
    comment: BoostyComment,
    accent: Color,
    depth: Int = 0,
    modifier: Modifier = Modifier
) {
    val indent = (depth * 18).dp
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = indent)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) BystiColors.SurfaceElevated else BystiColors.Surface.copy(alpha = 0.92f))
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) BystiColors.TextPrimary else Color.White.copy(alpha = 0.08f),
                RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!comment.avatarUrl.isNullOrBlank()) {
                CatalogImage(comment.avatarUrl, Modifier.size(32.dp).clip(CircleShape), maxWidth = 128, maxHeight = 128)
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    comment.authorName ?: BystiStrings.tr("Пользователь", "User"),
                    color = BystiColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                comment.createdAtSeconds?.let {
                    Text(formatCommentDate(it), color = BystiColors.TextDisabled, fontSize = 11.sp)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                comment.isDeleted -> BystiStrings.tr("Комментарий удалён", "Comment deleted")
                comment.isBlocked -> BystiStrings.tr("Комментарий недоступен", "Comment unavailable")
                comment.text.isNotBlank() -> comment.text
                else -> BystiStrings.tr("Без текста", "No text")
            },
            color = if (comment.isDeleted || comment.isBlocked) BystiColors.TextDisabled else BystiColors.TextSecondary,
            fontSize = 14.sp,
            lineHeight = 19.sp
        )
        if (comment.replyCount > 0 && comment.replies.isEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(BystiStrings.tr("Ответов: ${comment.replyCount}", "Replies: ${comment.replyCount}"), color = accent, fontSize = 11.sp)
        }
        if (comment.replies.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                comment.replies.forEach { reply -> CommentCard(reply, accent, depth + 1) }
            }
        }
    }
}


@Composable
private fun PreviewInlineCommentCard(comment: BoostyComment) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BystiColors.Surface.copy(alpha = 0.92f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            comment.authorName ?: BystiStrings.tr("Пользователь", "User"),
            color = BystiColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                comment.isDeleted -> BystiStrings.tr("Комментарий удалён", "Comment deleted")
                comment.isBlocked -> BystiStrings.tr("Комментарий недоступен", "Comment unavailable")
                comment.text.isNotBlank() -> comment.text
                else -> BystiStrings.tr("Без текста", "No text")
            },
            color = if (comment.isDeleted || comment.isBlocked) BystiColors.TextDisabled else BystiColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatCommentDate(timestampSeconds: Long): String {
    if (timestampSeconds <= 0) return ""
    val millis = if (timestampSeconds < 10_000_000_000L) timestampSeconds * 1000 else timestampSeconds
    return java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale("ru")).format(java.util.Date(millis))
}

private fun formatPreviewDate(timestamp: Long): String {
    if (timestamp <= 0) return ""
    val millis = if (timestamp < 10_000_000_000L) timestamp * 1000 else timestamp
    return java.text.SimpleDateFormat("d MMM", java.util.Locale("ru")).format(java.util.Date(millis))
}


private fun formatPreviewTimeMs(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun formatPreviewDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
