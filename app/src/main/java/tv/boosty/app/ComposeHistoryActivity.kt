package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Library screen: continue watching, history, watch later, favourites and the
 * last playback queue. All personal lists are scoped to the current account.
 */
class ComposeHistoryActivity : ComponentActivity() {
    private var historyViewModel: HistoryViewModel? = null
    private var libraryRefresh by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val settings = SettingsRepository(this)
        val accent = settings.accentColor(android.graphics.Color.rgb(255, 92, 0))
        val backgroundStyle = settings.backgroundStyle()
        window.decorView.background = BoostyBackgroundDrawable(this, backgroundStyle, accent)
        val repository = SharedPreferencesHistoryRepository(applicationContext)
        val libraryRepository = PersonalLibraryRepository.get(applicationContext)

        setContent {
            val vm: HistoryViewModel = viewModel(factory = HistoryViewModelFactory(repository))
            historyViewModel = vm
            BystiTheme {
                BystiAppFrame(section = BystiSection.History) {
                    LibraryScreen(
                        viewModel = vm,
                        libraryRepository = libraryRepository,
                        refreshKey = libraryRefresh,
                        accent = BystiColors.Accent,
                        onBack = { finish() },
                        onLibraryChanged = { libraryRefresh += 1 },
                        onPlay = { video, queue, position -> playVideo(video, queue, position) }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        historyViewModel?.refresh()
        libraryRefresh += 1
    }

    private fun playVideo(
        video: BoostyApiClient.Video,
        queue: List<BoostyApiClient.Video>,
        resumePosition: Long
    ) {
        VideoLaunch.play(this, video, resumePosition, queue)
    }
}

private enum class LibraryTab(val fallback: String) {
    Continue(BystiStrings.tr("Продолжить", "Continue")),
    History("История"),
    Later(BystiStrings.tr("Позже", "Later")),
    Favorites(BystiStrings.tr("Избранное", "Favorites")),
    Queue(BystiStrings.tr("Очередь", "Queue"));

    fun label(): String = when (this) {
        Continue -> BystiStrings.tr(BystiStrings.tr("Продолжить", "Continue"), "Continue")
        History -> BystiStrings.tr("История", "History")
        Later -> BystiStrings.tr(BystiStrings.tr("Позже", "Later"), "Watch later")
        Favorites -> BystiStrings.tr(BystiStrings.tr("Избранное", "Favorites"), "Favorites")
        Queue -> BystiStrings.tr(BystiStrings.tr("Очередь", "Queue"), "Queue")
    }
}


private enum class LibraryFilter { All, Unwatched, Watched }

private enum class LibrarySort(val stored: String) {
    Recent("recent"),
    Newest("newest"),
    Oldest("oldest"),
    Title("title"),
    Duration("duration");

    fun label(): String = when (this) {
        Recent -> BystiStrings.tr("Недавно просмотренные", "Recently watched")
        Newest -> BystiStrings.tr("Сначала новые", "Newest first")
        Oldest -> BystiStrings.tr("Сначала старые", "Oldest first")
        Title -> BystiStrings.tr("По названию", "By title")
        Duration -> BystiStrings.tr("По длительности", "By duration")
    }

    companion object {
        fun fromStored(value: String): LibrarySort =
            entries.firstOrNull { it.stored == value } ?: Newest
    }
}

private fun libraryDateMs(timestamp: Long): Long =
    if (timestamp <= 0L) 0L else if (timestamp < 10_000_000_000L) timestamp * 1000 else timestamp

private fun sortLibraryVideos(
    videos: List<BoostyApiClient.Video>,
    sort: LibrarySort,
    watchRecords: Map<String, WatchProgress>
): List<BoostyApiClient.Video> = when (sort) {
    LibrarySort.Recent -> videos.sortedByDescending { watchRecords[it.id]?.lastViewedAtMs ?: 0L }
    LibrarySort.Newest -> videos.sortedByDescending { libraryDateMs(it.date) }
    LibrarySort.Oldest -> videos.sortedBy { libraryDateMs(it.date) }
    LibrarySort.Title -> videos.sortedBy { it.displayTitle().lowercase() }
    LibrarySort.Duration -> videos.sortedByDescending { it.duration ?: 0L }
}

@Composable
private fun LibraryScreen(
    viewModel: HistoryViewModel,
    libraryRepository: PersonalLibraryRepository,
    refreshKey: Int,
    accent: Color,
    onBack: () -> Unit,
    onLibraryChanged: () -> Unit,
    onPlay: (BoostyApiClient.Video, List<BoostyApiClient.Video>, Long) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val watchRepository = remember(context) { WatchProgressRepository.get(context) }
    val watchRecords by watchRepository.progress.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf(LibraryTab.Continue) }
    var filter by remember { mutableStateOf(LibraryFilter.All) }
    var showClearConfirmation by remember { mutableStateOf(false) }
    var showSortDialog by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(LibrarySort.fromStored(libraryRepository.librarySort())) }
    var queueActionVideo by remember { mutableStateOf<BoostyApiClient.Video?>(null) }
    val firstCard = remember { FocusRequester() }
    val gridState = rememberLazyGridState()

    val later = remember(refreshKey) { libraryRepository.watchLater() }
    val favorites = remember(refreshKey) { libraryRepository.favorites() }
    val queue = remember(refreshKey) { libraryRepository.queue() }
    val marks = remember(refreshKey) { libraryRepository.marks() }

    val continueVideos = remember(state.videos, watchRecords, marks) {
        state.videos
            .filter { video ->
                val record = watchRecords[video.id]
                video.id !in marks && record?.completed != true && (record?.positionMs ?: 0L) > 5_000L
            }
            .sortedByDescending { watchRecords[it.id]?.lastViewedAtMs ?: 0L }
    }

    val baseVideos = when (tab) {
        LibraryTab.Continue -> continueVideos
        LibraryTab.History -> state.videos
        LibraryTab.Later -> later
        LibraryTab.Favorites -> favorites
        LibraryTab.Queue -> queue?.items.orEmpty()
    }
    val videos = remember(baseVideos, filter, tab, watchRecords, marks) {
        when (tab) {
            LibraryTab.History, LibraryTab.Continue -> when (filter) {
                LibraryFilter.All -> baseVideos
                LibraryFilter.Unwatched -> baseVideos.filter { video ->
                    val record = watchRecords[video.id]
                    video.id !in marks && record?.completed != true
                }
                LibraryFilter.Watched -> baseVideos.filter { video ->
                    val record = watchRecords[video.id]
                    video.id in marks || record?.completed == true
                }
            }
            else -> baseVideos
        }
    }

    val sortedVideos = remember(videos, sort, watchRecords) {
        if (tab == LibraryTab.Queue) videos else sortLibraryVideos(videos, sort, watchRecords)
    }

    LaunchedEffect(tab, filter, sort) {
        if (tab != LibraryTab.Queue) gridState.scrollToItem(0)
    }

    BackHandler(onBack = onBack)

    if (showSortDialog) {
        val options = if (tab == LibraryTab.History || tab == LibraryTab.Continue) {
            LibrarySort.entries
        } else {
            LibrarySort.entries.filter { it != LibrarySort.Recent }
        }
        AlertDialog(
            onDismissRequest = { showSortDialog = false },
            title = { Text(BystiStrings.tr("Сортировка", "Sorting")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    options.forEach { option ->
                        BystiPillButton(
                            text = option.label(),
                            onClick = {
                                sort = option
                                libraryRepository.setLibrarySort(option.stored)
                                showSortDialog = false
                            },
                            accent = accent,
                            primary = sort == option,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSortDialog = false }) { Text(BystiStrings.tr("Закрыть", "Close")) }
            }
        )
    }

    queueActionVideo?.let { target ->
        val currentQueue = libraryRepository.queue()
        val idx = currentQueue?.items?.indexOfFirst { it.id == target.id } ?: -1
        AlertDialog(
            onDismissRequest = { queueActionVideo = null },
            title = { Text(target.displayTitle(), maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BystiPillButton(
                        BystiStrings.tr("Воспроизвести отсюда", "Play from here"),
                        onClick = {
                            val q = libraryRepository.queue()
                            val i = q?.items?.indexOfFirst { it.id == target.id } ?: -1
                            if (q != null && i >= 0) onPlay(q.items[i], q.items, if (i == q.index) q.positionMs else 0L)
                            queueActionVideo = null
                        },
                        accent = accent,
                        primary = true,
                        icon = BystiIcon.Play,
                        modifier = Modifier.fillMaxWidth()
                    )
                    BystiPillButton(
                        BystiStrings.tr("Выше", "Move up"),
                        onClick = {
                            libraryRepository.moveQueueItem(target.id, -1)
                            queueActionVideo = null
                            onLibraryChanged(); viewModel.refresh()
                        },
                        accent = accent,
                        enabled = idx > 0,
                        modifier = Modifier.fillMaxWidth()
                    )
                    BystiPillButton(
                        BystiStrings.tr("Ниже", "Move down"),
                        onClick = {
                            libraryRepository.moveQueueItem(target.id, 1)
                            queueActionVideo = null
                            onLibraryChanged(); viewModel.refresh()
                        },
                        accent = accent,
                        enabled = currentQueue != null && idx >= 0 && idx < currentQueue.items.lastIndex,
                        modifier = Modifier.fillMaxWidth()
                    )
                    BystiPillButton(
                        BystiStrings.tr("Убрать из очереди", "Remove from queue"),
                        onClick = {
                            libraryRepository.removeFromQueue(target.id)
                            queueActionVideo = null
                            onLibraryChanged(); viewModel.refresh()
                        },
                        accent = accent,
                        icon = BystiIcon.Close,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { queueActionVideo = null }) { Text(BystiStrings.tr("Закрыть", "Close")) }
            }
        )
    }

    if (showClearConfirmation) {
        val title = when (tab) {
            LibraryTab.Later -> BystiStrings.tr("Очистить «Позже»?", "Clear Watch later?")
            LibraryTab.Favorites -> BystiStrings.tr("Очистить избранное?", "Clear favorites?")
            LibraryTab.Queue -> BystiStrings.tr("Очистить очередь?", "Clear queue?")
            else -> BystiStrings.tr("Очистить историю?", "Clear history?")
        }
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text(title) },
            text = {
                Text(BystiStrings.tr("Будут удалены только данные выбранного списка текущего аккаунта.", "Only the selected list of the current account will be deleted."))
            },
            confirmButton = {
                TextButton(onClick = {
                    when (tab) {
                        LibraryTab.Later -> libraryRepository.clearWatchLater()
                        LibraryTab.Favorites -> libraryRepository.clearFavorites()
                        LibraryTab.Queue -> libraryRepository.clearQueue()
                        else -> viewModel.clearHistory()
                    }
                    showClearConfirmation = false
                    onLibraryChanged()
                    viewModel.refresh()
                }) { Text(BystiStrings.tr("Очистить", "Clear")) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) { Text(BystiStrings.tr("Отмена", "Cancel")) }
            }
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = BystiDimens.ContentPadding, vertical = 16.dp)
    ) {
        BystiPageHeader(
            title = BystiStrings.tr("Библиотека", "Library"),
            subtitle = BystiStrings.tr("История, позже, избранное и очередь", "History, watch later, favorites and queue"),
            modifier = Modifier.padding(bottom = 10.dp),
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BystiPillButton(
                        BystiStrings.tr("Очистить", "Clear"),
                        onClick = { showClearConfirmation = true },
                        accent = accent,
                        icon = BystiIcon.Close,
                        enabled = sortedVideos.isNotEmpty()
                    )
                    BystiPillButton(
                        BystiStrings.tr("Назад", "Back"),
                        onClick = onBack,
                        accent = accent,
                        icon = BystiIcon.Back
                    )
                }
            }
        )

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(LibraryTab.entries) { item ->
                BystiPillButton(
                    text = item.label(),
                    onClick = { tab = item; if (item != LibraryTab.History && item != LibraryTab.Continue) filter = LibraryFilter.All },
                    accent = accent,
                    primary = tab == item
                )
            }
        }
        if (tab == LibraryTab.History || tab == LibraryTab.Continue) {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    BystiPillButton(
                        text = BystiStrings.tr("Все", "All"),
                        onClick = { filter = LibraryFilter.All },
                        accent = accent,
                        primary = filter == LibraryFilter.All
                    )
                }
                item {
                    BystiPillButton(
                        text = BystiStrings.tr("Непросмотренные", "Unwatched"),
                        onClick = { filter = LibraryFilter.Unwatched },
                        accent = accent,
                        primary = filter == LibraryFilter.Unwatched
                    )
                }
                item {
                    BystiPillButton(
                        text = BystiStrings.tr("Просмотренные", "Watched"),
                        onClick = { filter = LibraryFilter.Watched },
                        accent = accent,
                        primary = filter == LibraryFilter.Watched
                    )
                }
            }
        }

        if (tab != LibraryTab.Queue) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BystiPillButton(
                    text = BystiStrings.tr("Сортировка: ${sort.label()}", "Sort: ${sort.label()}"),
                    onClick = { showSortDialog = true },
                    accent = accent
                )
            }
        }

        if (tab == LibraryTab.Queue && queue != null) {
            BystiPillButton(
                text = BystiStrings.tr("Продолжить очередь", "Resume queue"),
                onClick = {
                    queue.items.getOrNull(queue.index)?.let { video ->
                        onPlay(video, queue.items, queue.positionMs)
                    }
                },
                accent = accent,
                primary = true,
                icon = BystiIcon.Play,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        if (sortedVideos.isEmpty()) {
            val message = when (tab) {
                LibraryTab.Continue -> BystiStrings.tr("Нет начатых видео. Начните смотреть — здесь появится продолжение.", "No started videos yet. Start watching and continue-watching will appear here.") to BystiStrings.tr("Продолжение пусто", "Nothing to continue")
                LibraryTab.History -> BystiStrings.tr("Здесь появятся видео, которые вы начали смотреть.", "Videos you start watching will appear here.") to BystiStrings.tr("История пуста", "History is empty")
                LibraryTab.Later -> BystiStrings.tr("Добавляйте видео кнопкой «Позже» в предпросмотре.", "Add videos with Watch later in the preview.") to BystiStrings.tr("Смотреть позже пуст", "Watch later is empty")
                LibraryTab.Favorites -> BystiStrings.tr("Добавляйте видео кнопкой «Избранное» в предпросмотре.", "Add videos with Favorites in the preview.") to BystiStrings.tr("Избранное пусто", "Favorites are empty")
                LibraryTab.Queue -> BystiStrings.tr("Очередь появится после запуска видео.", "The queue appears after you start a video.") to BystiStrings.tr("Очередь пуста", "Queue is empty")
            }
            BystiMessageState(title = message.second, message = message.first)
            return@Column
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = BystiDimens.CardWidth),
            modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(BystiDimens.CardGap),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            state = gridState
        ) {
            itemsIndexed(sortedVideos, key = { index, video -> "${video.id}#${index}" }) { index, video ->
                val record = watchRecords[video.id]
                val watched = record?.completed == true || video.id in marks
                val fraction = when {
                    watched -> 1f
                    record == null -> null
                    record.durationMs > 0L -> record.positionMs.toFloat() / record.durationMs
                    else -> null
                }
                val resume = if (tab == LibraryTab.Queue && queue != null && index == queue.index) {
                    queue.positionMs
                } else {
                    record?.positionMs ?: 0L
                }
                BystiMediaCard(
                    title = video.displayTitle(),
                    subtitle = listOfNotNull(
                        video.creator.takeIf { it.isNotBlank() },
                        libraryDate(video.date).takeIf { it.isNotBlank() },
                        if (tab == LibraryTab.Later) BystiStrings.tr("Позже", "Later") else null,
                        if (tab == LibraryTab.Favorites) BystiStrings.tr("Избранное", "Favorites") else null,
                        if (tab == LibraryTab.Queue) BystiStrings.tr("Очередь", "Queue") else null,
                        if (resume > 5_000L && !watched) BystiStrings.tr("Продолжить", "Continue") else null
                    ).joinToString(" · "),
                    imageUrl = video.preview,
                    accent = accent,
                    width = null,
                    duration = video.duration?.takeIf { it > 0 }?.let { seconds ->
                        val minutes = seconds / 60
                        if (minutes > 0) "$minutes мин" else "$seconds сек"
                    },
                    badge = if (watched) BystiStrings.tr("ПРОСМОТРЕНО", "WATCHED") else null,
                    progress = fraction,
                    modifier = if (index == 0) Modifier.focusRequester(firstCard) else Modifier,
                    onClick = {
                        if (tab == LibraryTab.Queue) queueActionVideo = video
                        else onPlay(video, videos, resume)
                    }
                )
            }
        }
    }
}

private fun libraryDate(timestamp: Long): String {
    if (timestamp <= 0) return ""
    return java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale(if (BystiRuntime.language == "en") "en" else "ru")).format(
        java.util.Date(if (timestamp < 10_000_000_000L) timestamp * 1000 else timestamp)
    )
}
