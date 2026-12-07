package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.concurrent.Executors

/**
 * Full catalog: one section per subscribed author, with that author's videos
 * directly underneath. Author covers and first video pages are loaded lazily as
 * sections are composed, so cheap TV boxes never fetch everything at once.
 */
class BystiCatalogActivity : ComponentActivity() {
    private val io = Executors.newFixedThreadPool(3)

    private var authors by mutableStateOf<List<BoostyApiClient.Creator>>(emptyList())
    private var authorsLoading by mutableStateOf(true)
    private var authorsError by mutableStateOf<String?>(null)
    private val videosByAuthor = mutableStateMapOf<String, List<BoostyApiClient.Video>>()
    private val loadingVideos = mutableStateMapOf<String, Boolean>()
    private val nextOffsets = mutableStateMapOf<String, String?>()
    private val hasMoreByAuthor = mutableStateMapOf<String, Boolean>()
    private var tagDialog by mutableStateOf<SettingsChoiceDialogState?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val settings = SettingsRepository(this)
        val accent = settings.accentColor(0xFFFF5C00.toInt())
        window.decorView.background = BoostyBackgroundDrawable(this, settings.backgroundStyle(), accent)

        setContent {
            BystiTheme {
                BystiAppFrame(section = BystiSection.Catalog) {
                    BystiCatalogScreen(
                        authors = authors,
                        authorsLoading = authorsLoading,
                        authorsError = authorsError,
                        videosByAuthor = videosByAuthor,
                        loadingVideos = loadingVideos,
                        hasMoreByAuthor = hasMoreByAuthor,
                        onRetryAuthors = ::loadAuthors,
                        onLoadAuthorVideos = { creator -> loadAuthorVideos(creator) },
                        onLoadMoreAuthorVideos = { creator -> loadAuthorVideos(creator, append = true) },
                        onOpenAuthor = ::openAuthor,
                        onOpenTags = ::loadAuthorTags,
                        onPlay = ::playVideo
                    )
                }
                SettingsChoiceDialog(
                    state = tagDialog,
                    accent = BystiColors.Accent,
                    onDismiss = { tagDialog = null }
                )
            }
        }
        loadAuthors()
    }

    override fun onResume() {
        super.onResume()
        if (authors.isEmpty() && !authorsLoading) loadAuthors()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun loadAuthors() {
        authorsLoading = true
        authorsError = null
        io.execute {
            val result = runCatching { BoostyApiClient(this).subscriptions() }
            runOnUiThread {
                authorsLoading = false
                result.onSuccess { list ->
                    authors = list
                    if (list.isEmpty()) authorsError = null
                }.onFailure { failure ->
                    authorsError = failure.message ?: BystiStrings.tr("Не удалось загрузить авторов", "Could not load authors")
                }
            }
        }
    }

    private fun loadAuthorVideos(creator: BoostyApiClient.Creator, append: Boolean = false) {
        val key = creatorKey(creator.blogUrl)
        if (loadingVideos[key] == true) return
        if (!append && videosByAuthor.containsKey(key)) return
        val offset = if (append) nextOffsets[key] else null
        if (append && (offset.isNullOrBlank() || hasMoreByAuthor[key] != true)) return
        loadingVideos[key] = true
        io.execute {
            // At most 30 videos per request; pressing the button again continues
            // from the returned offset instead of loading the whole archive.
            val page = runCatching {
                BoostyApiClient(this).postsPage(creator.blogUrl, offset, limit = 30)
            }.getOrNull()
            runOnUiThread {
                val current = if (append) videosByAuthor[key].orEmpty() else emptyList()
                val merged = (current + page?.items.orEmpty()).distinctBy { it.id }.take(2_000)
                videosByAuthor[key] = merged
                nextOffsets[key] = page?.nextOffset
                hasMoreByAuthor[key] = page?.hasNext == true &&
                    !page.nextOffset.isNullOrBlank() &&
                    merged.size < 2_000
                loadingVideos[key] = false
            }
        }
    }

    private fun loadAuthorTags(creator: BoostyApiClient.Creator) {
        Toast.makeText(this, BystiStrings.tr("Загружаем хештеги…", "Loading tags…"), Toast.LENGTH_SHORT).show()
        io.execute {
            val tags = runCatching {
                BoostyApiClient(this).blogTags(creator.blogUrl)
            }.getOrDefault(emptyList())
            runOnUiThread {
                if (tags.isEmpty()) {
                    Toast.makeText(
                        this,
                        BystiStrings.tr("У автора «${creator.name}» не найдены хештеги", "No tags found for ${creator.name}"),
                        Toast.LENGTH_LONG
                    ).show()
                    return@runOnUiThread
                }
                tagDialog = SettingsChoiceDialogState(
                    title = BystiStrings.tr("Хештеги · ${creator.name}", "Tags · ${creator.name}"),
                    options = tags.map { "# ${it.title}" },
                    selectedIndex = -1,
                    dismissLabel = BystiStrings.tr("Назад", "Back"),
                    onSelected = { index ->
                        tags.getOrNull(index)?.let { tag ->
                            startActivity(
                                Intent(this, ComposeCatalogActivity::class.java)
                                    .putExtra(CatalogContract.EXTRA_MODE, "creator")
                                    .putExtra(CatalogContract.EXTRA_CREATOR_BLOG, creator.blogUrl)
                                    .putExtra(CatalogContract.EXTRA_CREATOR_NAME, creator.name)
                                    .putExtra(CatalogContract.EXTRA_TAG_ID, tag.id)
                                    .putExtra(CatalogContract.EXTRA_TAG_TITLE, "# ${tag.title}")
                            )
                        }
                    }
                )
            }
        }
    }

    private fun openAuthor(creator: BoostyApiClient.Creator) {
        startActivity(
            Intent(this, ComposeCatalogActivity::class.java)
                .putExtra(CatalogContract.EXTRA_MODE, "creator")
                .putExtra(CatalogContract.EXTRA_CREATOR_BLOG, creator.blogUrl)
                .putExtra(CatalogContract.EXTRA_CREATOR_NAME, creator.name)
        )
    }

    private fun playVideo(video: BoostyApiClient.Video, queue: List<BoostyApiClient.Video>) {
        val resume = WatchProgressRepository.get(this).get(video.id)?.positionMs ?: 0L
        VideoLaunch.play(this, video, resume, queue)
    }

    companion object {
        internal fun creatorKey(blogUrl: String): String =
            blogUrl.trim().trim('/').lowercase()
    }
}

@Composable
private fun BystiCatalogScreen(
    authors: List<BoostyApiClient.Creator>,
    authorsLoading: Boolean,
    authorsError: String?,
    videosByAuthor: Map<String, List<BoostyApiClient.Video>>,
    loadingVideos: Map<String, Boolean>,
    hasMoreByAuthor: Map<String, Boolean>,
    onRetryAuthors: () -> Unit,
    onLoadAuthorVideos: (BoostyApiClient.Creator) -> Unit,
    onLoadMoreAuthorVideos: (BoostyApiClient.Creator) -> Unit,
    onOpenAuthor: (BoostyApiClient.Creator) -> Unit,
    onOpenTags: (BoostyApiClient.Creator) -> Unit,
    onPlay: (BoostyApiClient.Video, List<BoostyApiClient.Video>) -> Unit
) {
    val context = LocalContext.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val watchRepository = remember(context) { WatchProgressRepository.get(context) }
    val watchRecords by watchRepository.progress.collectAsStateWithLifecycle()
    var onlyNew by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchAuthor by remember { mutableStateOf<BoostyApiClient.Creator?>(null) }
    var query by remember { mutableStateOf("") }
    var pickerDialog by remember { mutableStateOf<SettingsChoiceDialogState?>(null) }
    val searchFocus = remember { FocusRequester() }

    fun openAuthorPicker(forSearch: Boolean) {
        if (authors.isEmpty()) return
        pickerDialog = SettingsChoiceDialogState(
            title = if (forSearch) BystiStrings.tr("Поиск видео — выберите автора", "Search videos — choose an author") else BystiStrings.tr("Хештеги — выберите автора", "Tags — choose an author"),
            options = authors.map { it.name },
            selectedIndex = -1,
            dismissLabel = BystiStrings.tr("Отмена", "Cancel"),
            onSelected = { index ->
                authors.getOrNull(index)?.let { author ->
                    if (forSearch) {
                        searchAuthor = author
                        query = ""
                        showSearch = true
                    } else {
                        onOpenTags(author)
                    }
                }
            }
        )
    }

    LaunchedEffect(showSearch, searchAuthor?.blogUrl) {
        if (showSearch) {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            runCatching { searchFocus.requestFocus() }
        }
    }

    LaunchedEffect(searchAuthor?.blogUrl) {
        searchAuthor?.let(onLoadAuthorVideos)
    }

    BackHandler(enabled = showSearch) {
        showSearch = false
        searchAuthor = null
        query = ""
        keyboard?.hide()
    }

    Column(Modifier.fillMaxSize().padding(start = 30.dp, end = 30.dp, top = 22.dp, bottom = 20.dp)) {
        BystiPageHeader(
            title = BystiStrings.tr("Видео", "Videos"),
            subtitle = BystiStrings.tr("Авторы и их видео", "Authors and their videos"),
            modifier = Modifier.padding(bottom = 10.dp),
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BystiPillButton(
                        BystiStrings.tr("Хештеги", "Tags"),
                        onClick = { openAuthorPicker(forSearch = false) },
                        icon = BystiIcon.Catalog,
                        enabled = authors.isNotEmpty()
                    )
                    BystiPillButton(
                        BystiStrings.tr("Только новое", "Only new"),
                        onClick = { onlyNew = !onlyNew },
                        primary = onlyNew,
                        icon = BystiIcon.Check
                    )
                    BystiPillButton(
                        BystiStrings.tr("Поиск", "Search"),
                        onClick = {
                            if (showSearch) {
                                showSearch = false
                                searchAuthor = null
                                query = ""
                                keyboard?.hide()
                            } else {
                                openAuthorPicker(forSearch = true)
                            }
                        },
                        primary = showSearch,
                        icon = BystiIcon.Search,
                        enabled = authors.isNotEmpty()
                    )
                }
            }
        )

        if (showSearch && searchAuthor != null) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .focusRequester(searchFocus),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                label = { Text(BystiStrings.tr("Поиск видео у автора «${searchAuthor?.name.orEmpty()}»", "Search videos by ${searchAuthor?.name.orEmpty()}")) },
                placeholder = { Text(BystiStrings.tr("Введите часть названия", "Enter part of the title")) }
            )
        }

        when {
            authorsLoading -> BystiLoadingState(BystiStrings.tr("Загружаем авторов…", "Loading authors…"))
            authorsError != null -> BystiMessageState(
                title = BystiStrings.tr("Не удалось загрузить каталог", "Could not load the catalog"),
                message = authorsError,
                actionText = BystiStrings.tr("Повторить", "Retry"),
                onAction = onRetryAuthors
            )
            authors.isEmpty() -> BystiMessageState(
                title = BystiStrings.tr("Авторов пока нет", "No authors yet"),
                message = BystiStrings.tr("Подпишитесь на авторов в Boosty, чтобы увидеть их видео в каталоге.", "Subscribe to authors on Boosty to see their videos here.")
            )
            else -> {
                val visibleAuthors = searchAuthor?.let { listOf(it) } ?: authors
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    items(visibleAuthors, key = { BystiCatalogActivity.creatorKey(it.blogUrl) }) { author ->
                        val key = BystiCatalogActivity.creatorKey(author.blogUrl)
                        val videos = videosByAuthor[key].orEmpty()
                        LaunchedEffect(key) { onLoadAuthorVideos(author) }
                        val authorQuery = if (searchAuthor?.blogUrl == author.blogUrl) query else ""
                        val filtered = remember(videos, authorQuery, onlyNew, watchRecords) {
                            val q = authorQuery.trim()
                            val byTitle = if (q.isEmpty()) videos else videos.filter {
                                it.displayTitle().contains(q, ignoreCase = true)
                            }
                            if (onlyNew) byTitle.filter { watchRecords[it.id]?.completed != true } else byTitle
                        }
                        CatalogAuthorSection(
                            author = author,
                            videos = videos,
                            filteredVideos = filtered,
                            loading = loadingVideos[key] == true,
                            hasMore = hasMoreByAuthor[key] == true,
                            hasQuery = authorQuery.isNotBlank(),
                            onOpenAuthor = { onOpenAuthor(author) },
                            onLoadMore = { onLoadMoreAuthorVideos(author) },
                            onPlay = onPlay
                        )
                    }
                }
            }
        }
    }

    SettingsChoiceDialog(
        state = pickerDialog,
        accent = BystiColors.Accent,
        onDismiss = { pickerDialog = null }
    )
}

@Composable
private fun CatalogAuthorSection(
    author: BoostyApiClient.Creator,
    videos: List<BoostyApiClient.Video>,
    filteredVideos: List<BoostyApiClient.Video>,
    loading: Boolean,
    hasMore: Boolean,
    hasQuery: Boolean,
    onOpenAuthor: () -> Unit,
    onLoadMore: () -> Unit,
    onPlay: (BoostyApiClient.Video, List<BoostyApiClient.Video>) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        CatalogAuthorHeader(
            author = author,
            coverUrl = author.coverUrl,
            fallbackPreview = videos.firstOrNull()?.preview,
            videoCount = videos.size,
            onOpenAuthor = onOpenAuthor
        )
        Spacer(Modifier.height(10.dp))
        when {
            loading && videos.isEmpty() -> BystiLoadingState(
                BystiStrings.tr("Загружаем видео автора…", "Loading author videos…"),
                modifier = Modifier.height(110.dp)
            )
            filteredVideos.isEmpty() -> Text(
                if (hasQuery) BystiStrings.tr("У этого автора нет видео с таким названием.", "This author has no videos with that title.")
                else BystiStrings.tr("У автора пока нет доступных видео.", "This author has no available videos yet."),
                color = BystiColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            else -> Column {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(BystiDimens.CardGap),
                    contentPadding = PaddingValues(end = 12.dp)
                ) {
                    items(filteredVideos, key = { it.id }) { video ->
                        BystiMediaCard(
                            title = video.displayTitle(),
                            subtitle = listOfNotNull(
                                video.creator.takeIf { it.isNotBlank() },
                                formatCatalogDate(video.date)
                            ).joinToString(" · "),
                            imageUrl = video.preview,
                            accent = BystiColors.Accent,
                            duration = video.duration?.takeIf { it > 0 }?.let(::formatCatalogDuration),
                            onClick = { onPlay(video, videos) }
                        )
                    }
                }
                if (hasMore && !hasQuery) {
                    Spacer(Modifier.height(8.dp))
                    BystiPillButton(
                        if (loading) BystiStrings.tr("Загружаем…", "Loading…")
                        else BystiStrings.tr("Показать ещё 30", "Show 30 more"),
                        onClick = onLoadMore,
                        accent = BystiColors.Accent,
                        enabled = !loading,
                        icon = BystiIcon.Refresh
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogAuthorHeader(
    author: BoostyApiClient.Creator,
    coverUrl: String?,
    fallbackPreview: String?,
    videoCount: Int,
    onOpenAuthor: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(124.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(BystiColors.SurfaceElevated, BystiColors.Surface)
                )
            )
    ) {
        if (!coverUrl.isNullOrBlank()) {
            CatalogImage(
                url = coverUrl,
                modifier = Modifier.fillMaxSize(),
                scale = ContentScale.Crop,
                maxWidth = 960,
                maxHeight = 320
            )
        } else if (!fallbackPreview.isNullOrBlank()) {
            BystiArtwork(
                url = fallbackPreview,
                modifier = Modifier.fillMaxSize(),
                maxWidth = 960,
                maxHeight = 540
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Color(0xE60A0A0C),
                    0.55f to Color(0x990A0A0C),
                    1f to Color(0x330A0A0C)
                )
            )
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0x22000000),
                    1f to Color(0xCC000000)
                )
            )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { focused = it.isFocused }
                .bystiNeonRing(focused = focused, accent = BystiColors.Accent, cornerRadius = 16.dp)
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color = if (focused) BystiColors.Accent else Color.White.copy(alpha = 0.10f),
                    shape = shape
                )
                .clickable(
                    role = Role.Button,
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onOpenAuthor
                )
        )
        Row(
            modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!author.avatar.isNullOrBlank()) {
                CatalogImage(
                    url = author.avatar,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, BystiColors.Accent, CircleShape),
                    maxWidth = 256,
                    maxHeight = 256
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(BystiColors.Accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        author.name.firstOrNull()?.uppercase() ?: "A",
                        color = BystiColors.Accent,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    author.name.ifBlank { BystiStrings.tr("Автор Boosty", "Boosty author") },
                    color = BystiColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (videoCount > 0) BystiStrings.tr("$videoCount видео в каталоге", "$videoCount videos") else BystiStrings.tr("Видео загружаются…", "Loading videos…"),
                    color = BystiColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

private fun formatCatalogDate(timestamp: Long): String {
    if (timestamp <= 0) return ""
    val millis = if (timestamp < 10_000_000_000L) timestamp * 1000 else timestamp
    return java.text.SimpleDateFormat("d MMM", java.util.Locale("ru")).format(java.util.Date(millis))
}

private fun formatCatalogDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
