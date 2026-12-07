package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** First Compose catalog slice: feed, paged grid, video details and player handoff. */
class ComposeCatalogActivity : ComponentActivity() {
    private val catalogViewModelFactory by lazy(LazyThreadSafetyMode.NONE) {
        CatalogViewModelFactory(
            DefaultCatalogRepository(BoostyApiClient(applicationContext)),
            intent.getStringExtra(CatalogContract.EXTRA_CREATOR_BLOG),
            intent.getStringExtra(CatalogContract.EXTRA_TAG_ID)
        )
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val settings = SettingsRepository(this)
        val accent = settings.accentColor(android.graphics.Color.rgb(255, 92, 0))
        val backgroundStyle = settings.backgroundStyle()
        window.decorView.background = BoostyBackgroundDrawable(this, backgroundStyle, accent)
        val creatorBlog = intent.getStringExtra(CatalogContract.EXTRA_CREATOR_BLOG)
        val creatorName = intent.getStringExtra(CatalogContract.EXTRA_CREATOR_NAME)
        setContent {
            val catalogViewModel: CatalogViewModel = viewModel(factory = catalogViewModelFactory)
            BystiTheme {
                BystiAppFrame(section = BystiSection.Catalog) {
                    ComposeFeedScreen(
                        viewModel = catalogViewModel,
                        accent = BystiColors.Accent,
                        onBack = { finish() },
                        screenTitle = intent.getStringExtra(CatalogContract.EXTRA_TAG_TITLE)
                            ?.takeIf(String::isNotBlank)
                            ?: intent.getStringExtra(CatalogContract.EXTRA_CREATOR_NAME)
                                ?.takeIf(String::isNotBlank) ?: BystiStrings.tr("ВИДЕО", "VIDEO"),
                        onPlay = { video, position, queue -> playVideo(video, position, queue) },
                        onOpenAuthors = {
                            startActivity(Intent(this@ComposeCatalogActivity, ComposeSubscriptionsActivity::class.java))
                        },
                        onOpenTags = if (!creatorBlog.isNullOrBlank()) {
                            {
                                getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit()
                                    .putString("last_creator_blog", creatorBlog)
                                    .putString("last_creator_name", creatorName)
                                    .apply()
                                startActivity(Intent(this@ComposeCatalogActivity, ComposeTagsActivity::class.java))
                            }
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }

    private fun playVideo(video: BoostyApiClient.Video, resumePosition: Long, queue: List<BoostyApiClient.Video>) {
        VideoLaunch.play(this, video, resumePosition, queue)
    }
}

@Composable
private fun ComposeFeedScreen(
    viewModel: CatalogViewModel,
    accent: Color,
    onBack: () -> Unit,
    screenTitle: String,
    onPlay: (BoostyApiClient.Video, Long, List<BoostyApiClient.Video>) -> Unit,
    onOpenAuthors: () -> Unit,
    onOpenTags: (() -> Unit)?
) {
    val context = LocalContext.current
    val watchRepository = remember(context) { WatchProgressRepository.get(context) }
    val watchRecords by watchRepository.progress.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val videos = uiState.videos
    val firstCard = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var showSearch by remember { mutableStateOf(false) }
    var titleQuery by remember { mutableStateOf("") }
    val visibleVideos = remember(videos, titleQuery) {
        val query = titleQuery.trim()
        if (query.isEmpty()) videos
        else videos.filter { it.displayTitle().contains(query, ignoreCase = true) }
    }
    LaunchedEffect(showSearch) {
        if (showSearch) {
            androidx.compose.runtime.withFrameNanos { }
            androidx.compose.runtime.withFrameNanos { }
            runCatching { searchFocus.requestFocus() }
        }
    }
    val openVideo: (BoostyApiClient.Video) -> Unit = { video ->
        val legacyResume = context.getSharedPreferences("playback_positions", Activity.MODE_PRIVATE)
            .getLong("position_${video.id}", 0L)
        val resume = resolveResumePosition(watchRecords[video.id], legacyResume)
        onPlay(video, resume, videos)
    }

    LaunchedEffect(videos) {
        if (videos.isNotEmpty()) runCatching { firstCard.requestFocus() }
    }


    Column(
        Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 22.dp)
    ) {
        BystiPageHeader(
            title = screenTitle,
            subtitle = BystiStrings.tr("Видео автора", "Author videos"),
            modifier = Modifier.padding(bottom = 10.dp),
            trailing = {
                BystiPillButton(BystiStrings.tr("Назад", "Back"), onBack, accent = accent, icon = BystiIcon.Back)
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BystiPillButton(
                BystiStrings.tr("Авторы", "Authors"),
                onClick = onOpenAuthors,
                accent = accent,
                icon = BystiIcon.Subscriptions
            )
            BystiPillButton(
                BystiStrings.tr("Теги", "Tags"),
                onClick = { onOpenTags?.invoke() },
                accent = accent,
                icon = BystiIcon.Catalog,
                enabled = onOpenTags != null
            )
            BystiPillButton(
                BystiStrings.tr("Поиск видео", "Search videos"),
                onClick = {
                    if (showSearch) {
                        showSearch = false
                        titleQuery = ""
                        keyboard?.hide()
                    } else {
                        showSearch = true
                    }
                },
                accent = accent,
                primary = showSearch,
                icon = BystiIcon.Search
            )
        }
        if (showSearch) {
            OutlinedTextField(
                value = titleQuery,
                onValueChange = { titleQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .focusRequester(searchFocus),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                label = { Text(BystiStrings.tr("Поиск видео по названию", "Search videos by title")) },
                placeholder = { Text(BystiStrings.tr("Введите часть названия", "Enter part of the title")) }
            )
        }
        when {
            uiState.isLoading -> BystiLoadingState(BystiStrings.tr("Загружаем видео…", "Loading videos…"))
            uiState.error != null -> BystiMessageState(
                title = BystiStrings.tr("Не удалось загрузить видео", "Could not load videos"),
                message = uiState.error.orEmpty(),
                actionText = BystiStrings.tr("Повторить", "Retry"),
                onAction = { viewModel.retry() }
            )
            else -> {
                if (videos.isEmpty()) {
                    BystiMessageState(
                        title = BystiStrings.tr("Пока пусто", "Nothing here yet"),
                        message = BystiStrings.tr("В публикациях автора пока нет доступных видео.", "This author has no available videos yet."),
                        modifier = Modifier.weight(1f)
                    )
                } else if (visibleVideos.isEmpty()) {
                    BystiMessageState(
                        title = BystiStrings.tr("Ничего не найдено", "Nothing found"),
                        message = BystiStrings.tr("По названию «$titleQuery» видео на этой странице нет.", "No videos for “$titleQuery” on this page."),
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = BystiDimens.CardWidth),
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(visibleVideos, key = { it.id }) { video ->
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
                                        catalogDate(video.date)
                                    ).joinToString(" · "),
                                    imageUrl = video.preview,
                                    accent = accent,
                                    width = null,
                                    duration = video.duration?.takeIf { it > 0 }?.let { seconds ->
                                        val minutes = seconds / 60
                                        if (minutes > 0) "$minutes мин" else "$seconds сек"
                                    },
                                    badge = when {
                                        record?.completed == true -> BystiStrings.tr("ПРОСМОТРЕНО", "WATCHED")
                                        video.access?.contains("subscriber", ignoreCase = true) == true -> BystiStrings.tr("ПО ПОДПИСКЕ", "SUBSCRIPTION")
                                        else -> null
                                    },
                                    progress = fraction,
                                    modifier = if (video.id == visibleVideos.firstOrNull()?.id) {
                                        Modifier.focusRequester(firstCard)
                                    } else {
                                        Modifier
                                    },
                                    onClick = { openVideo(video) }
                                )
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BystiPillButton(BystiStrings.tr("Назад", "Back"), { viewModel.loadPreviousPage() },
                                accent = accent, enabled = uiState.page > 0, icon = BystiIcon.Back)
                            Text(
                                BystiStrings.tr("Страница ${uiState.page + 1}", "Page ${uiState.page + 1}"),
                                color = BystiColors.TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                            BystiPillButton(BystiStrings.tr("Далее", "Next"), { viewModel.loadNextPage() },
                                accent = accent, enabled = uiState.hasNext, icon = BystiIcon.ChevronRight)
                        }
                    }
                }
            }
        }
    }
}

private fun catalogDate(timestamp: Long): String {
    if (timestamp <= 0) return BystiStrings.tr("дата не указана", "date unknown")
    return SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        .format(Date(if (timestamp < 10_000_000_000L) timestamp * 1000 else timestamp))
}
