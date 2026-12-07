package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.content.Intent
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreatorSearchUiState(
    val query: String = "",
    val localCreators: List<FavoriteCreator> = emptyList(),
    val remoteCreators: List<BoostyApiClient.Creator> = emptyList(),
    val recentQueries: List<String> = emptyList(),
    val isLoadingSubscriptions: Boolean = true,
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasNext: Boolean = false,
    val error: String? = null,
    val subscriptionsError: String? = null
)

class CreatorSearchViewModel(
    private val repository: CatalogRepository,
    private val favorites: FavoriteCreatorsRepository,
    private val recentStore: RecentSearchStore
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        CreatorSearchUiState(
            localCreators = favorites.pinnedCreators(),
            recentQueries = recentStore.load()
        )
    )
    val uiState: StateFlow<CreatorSearchUiState> = _uiState.asStateFlow()
    private var subscriptions: List<BoostyApiClient.Creator>? = null
    private var searchJob: Job? = null
    private var nextOffset: String? = null
    private var requestedCursors = mutableSetOf<String>()
    private var searchGeneration = 0

    init { refreshSubscriptions() }

    fun setQuery(value: String) {
        val query = value.take(120)
        _uiState.update { it.copy(query = query, remoteCreators = emptyList(), error = null, hasNext = false, isLoadingMore = false) }
        searchJob?.cancel()
        searchGeneration++
        val generation = searchGeneration
        nextOffset = null
        requestedCursors.clear()
        if (query.trim().length < 2) {
            _uiState.update { it.copy(isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(450)
            val trimmed = query.trim()
            if (trimmed.length >= 2) {
                recentStore.save(trimmed)
                _uiState.update { it.copy(recentQueries = recentStore.load()) }
            }
            runSearch(trimmed, null, generation)
        }
    }

    fun refreshSubscriptions() {
        if (!repository.hasSession()) {
            _uiState.update {
                it.copy(isLoadingSubscriptions = false, subscriptionsError = BystiStrings.tr("Войдите в Boosty, чтобы загрузить подписки.", "Sign in to Boosty to load subscriptions."))
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSubscriptions = true, subscriptionsError = null) }
            try {
                val loaded = repository.loadSubscriptions()
                subscriptions = loaded
                val merged = favorites.mergeSubscriptions(loaded)
                _uiState.update { it.copy(localCreators = merged, isLoadingSubscriptions = false, subscriptionsError = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // Keep pins and the last known subscription snapshot; never merge an empty fallback.
                _uiState.update {
                    it.copy(
                        localCreators = subscriptions?.let(favorites::mergeSubscriptions) ?: favorites.pinnedCreators(),
                        isLoadingSubscriptions = false,
                        subscriptionsError = failure.message ?: BystiStrings.tr("Не удалось обновить подписки", "Could not refresh subscriptions")
                    )
                }
            }
        }
    }

    fun togglePin(creator: BoostyApiClient.Creator) {
        val currentSubscriptions = subscriptions
        val id = FavoriteCreatorsRepository.canonicalCreatorId(creator.blogUrl)
        if (currentSubscriptions?.any { FavoriteCreatorsRepository.canonicalCreatorId(it.blogUrl) == id } == true) return
        val existing = favorites.pinnedCreators().any { it.id == id }
        // Without a successful current subscription snapshot, an existing pin may
        // represent a real subscription; never allow an unsafe unpin.
        if (existing && currentSubscriptions == null) return
        if (existing) {
            favorites.unpin(id, currentSubscriptions.orEmpty())
        } else {
            favorites.pin(creator)
        }
        _uiState.update {
            it.copy(localCreators = currentSubscriptions?.let(favorites::mergeSubscriptions) ?: favorites.pinnedCreators())
        }
    }

    fun loadNextPage() {
        val state = _uiState.value
        val cursor = nextOffset ?: return
        if (!state.hasNext || state.isLoadingMore || cursor in requestedCursors) return
        requestedCursors += cursor
        viewModelScope.launch { runSearch(state.query.trim(), cursor, searchGeneration) }
    }

    private suspend fun runSearch(query: String, cursor: String?, generation: Int) {
        if (generation != searchGeneration) return
        _uiState.update {
            it.copy(isSearching = cursor == null, isLoadingMore = cursor != null, error = null)
        }
        try {
            val page = repository.searchCreators(query, cursor)
            if (generation != searchGeneration) return
            val existing = if (cursor == null) emptyList() else _uiState.value.remoteCreators
            val merged = (existing + page.creators).distinctBy {
                FavoriteCreatorsRepository.canonicalCreatorId(it.blogUrl)
            }.take(120)
            nextOffset = page.nextOffset?.takeIf { it !in requestedCursors && it != cursor }
            _uiState.update {
                it.copy(
                    remoteCreators = merged,
                    hasNext = page.hasNext && nextOffset != null && merged.size < 120,
                    isSearching = false,
                    isLoadingMore = false,
                    error = null
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (cursor != null) requestedCursors.remove(cursor)
            if (generation == searchGeneration) {
                _uiState.update {
                    it.copy(isSearching = false, isLoadingMore = false, error = failure.message ?: BystiStrings.tr("Поиск временно недоступен", "Search is temporarily unavailable"))
                }
            }
        }
    }
}

class CreatorSearchViewModelFactory(
    private val repository: CatalogRepository,
    private val favorites: FavoriteCreatorsRepository,
    private val recentStore: RecentSearchStore
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (!modelClass.isAssignableFrom(CreatorSearchViewModel::class.java)) {
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
        return CreatorSearchViewModel(repository, favorites, recentStore) as T
    }
}

class CreatorSearchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val settings = SettingsRepository(this)
        val accent = settings.accentColor(android.graphics.Color.rgb(255, 92, 0))
        window.decorView.background = BoostyBackgroundDrawable(this, settings.backgroundStyle(), accent)
        setContent {
            val recentStore = remember { RecentSearchStore(applicationContext) }
            val vm: CreatorSearchViewModel = viewModel(
                factory = CreatorSearchViewModelFactory(
                    DefaultCatalogRepository(BoostyApiClient(applicationContext)),
                    FavoriteCreatorsRepository(applicationContext),
                    recentStore
                )
            )
            BystiTheme {
                BystiAppFrame(section = BystiSection.Search) {
                    CreatorSearchScreen(
                        viewModel = vm,
                        accent = BystiColors.Accent,
                        onBack = { finish() },
                        onCreatorSelected = { creator ->
                            getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit()
                                .putString("last_creator_blog", creator.blogUrl)
                                .putString("last_creator_name", creator.name)
                                .apply()
                            startActivity(
                                Intent(this@CreatorSearchActivity, CreatorFeedActivity::class.java)
                                    .putExtra(CatalogContract.EXTRA_CREATOR_BLOG, creator.blogUrl)
                                    .putExtra(CatalogContract.EXTRA_CREATOR_NAME, creator.name)
                                    .putExtra(CreatorFeedActivity.EXTRA_CREATOR_AVATAR, creator.avatar)
                                    .putExtra(CreatorFeedActivity.EXTRA_CREATOR_DESCRIPTION, creator.description)
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CreatorSearchScreen(
    viewModel: CreatorSearchViewModel,
    accent: Color,
    onBack: () -> Unit,
    onCreatorSelected: (BoostyApiClient.Creator) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { searchFocus.requestFocus() } }
    BackHandler(onBack = onBack)

    val localMatches = remember(state.localCreators, state.query) {
        val q = state.query.trim().lowercase()
        if (q.isBlank()) state.localCreators
        else state.localCreators.filter {
            it.name.lowercase().contains(q) ||
                it.id.contains(q) ||
                it.description.orEmpty().lowercase().contains(q)
        }
    }
    val localMatchIds = remember(localMatches) { localMatches.map { it.id }.toSet() }
    val subscribedIds = remember(state.localCreators) {
        state.localCreators.filter { it.isSubscribed }.map { it.id }.toSet()
    }
    val remoteOnly = remember(state.remoteCreators, localMatchIds, subscribedIds) {
        state.remoteCreators.filterNot {
            val id = FavoriteCreatorsRepository.canonicalCreatorId(it.blogUrl)
            // Never duplicate a local match or a subscription. A pinned creator
            // outside the local text match may remain in remote results so its
            // action can correctly say "Открепить", not "Закрепить".
            id in localMatchIds || id in subscribedIds
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 22.dp)) {
        BystiPageHeader(
            title = BystiStrings.tr("Поиск авторов", "Author search"),
            subtitle = BystiStrings.tr("Найдите автора и закрепите его в библиотеке", "Find an author and pin them to your library"),
            modifier = Modifier.padding(bottom = 12.dp),
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BystiPillButton(
                        BystiStrings.tr("Подписки", "Subscriptions"),
                        onClick = { viewModel.refreshSubscriptions() },
                        accent = accent,
                        icon = BystiIcon.Refresh,
                        enabled = !state.isLoadingSubscriptions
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
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::setQuery,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp).focusRequester(searchFocus),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp),
            label = { Text(BystiStrings.tr("Имя автора или название блога", "Author name or blog")) },
            placeholder = { Text(BystiStrings.tr("Начните вводить минимум 2 символа", "Type at least 2 characters")) }
        )
        if (state.query.trim().length < 2 && state.recentQueries.isNotEmpty()) {
            Text(
                BystiStrings.tr("Недавние запросы", "Recent searches"),
                color = BystiColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
            androidx.compose.foundation.lazy.LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp)
            ) {
                items(state.recentQueries, key = { it }) { query ->
                    BystiPillButton(text = query, onClick = { viewModel.setQuery(query) })
                }
            }
        }
        if (state.subscriptionsError != null) {
            Text(
                BystiStrings.tr("Подписки: ${state.subscriptionsError}", "Subscriptions: ${state.subscriptionsError}"),
                color = BystiColors.Warning,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (localMatches.isNotEmpty()) {
                item {
                    BystiSectionHeader(title = BystiStrings.tr("Моя библиотека", "My library"), modifier = Modifier.padding(top = 4.dp))
                }
                items(localMatches, key = { "local-${it.id}" }) { item ->
                    CreatorResultRow(
                        name = item.name,
                        subtitle = if (item.isSubscribed) BystiStrings.tr("Подписка Boosty", "Boosty subscription") else BystiStrings.tr("Закреплён локально", "Pinned locally"),
                        avatar = item.avatar,
                        accent = accent,
                        actionText = if (item.canUnpin) BystiStrings.tr("Открепить", "Unpin") else if (item.isSubscribed) BystiStrings.tr("Подписка", "Subscribed") else "",
                        actionEnabled = item.canUnpin && state.subscriptionsError == null && !state.isLoadingSubscriptions,
                        onAction = {
                            viewModel.togglePin(BoostyApiClient.Creator(item.blogUrl, item.name, item.avatar, item.description))
                        },
                        onClick = {
                            onCreatorSelected(BoostyApiClient.Creator(item.blogUrl, item.name, item.avatar, item.description))
                        }
                    )
                }
            }
            if (state.query.trim().length >= 2) {
                item {
                    BystiSectionHeader(title = BystiStrings.tr("Результаты поиска", "Search results"), modifier = Modifier.padding(top = 4.dp))
                }
                if (state.isSearching) item { Text(BystiStrings.tr("Ищем авторов…", "Searching authors…"), color = BystiColors.TextSecondary) }
                if (state.error != null) item { Text(state.error.orEmpty(), color = BystiColors.Warning) }
                items(remoteOnly, key = { "remote-${FavoriteCreatorsRepository.canonicalCreatorId(it.blogUrl)}" }) { creator ->
                    val id = FavoriteCreatorsRepository.canonicalCreatorId(creator.blogUrl)
                    val isPinned = state.localCreators.any { it.id == id && it.canUnpin }
                    CreatorResultRow(
                        name = creator.name,
                        subtitle = creator.description.orEmpty().ifBlank { BystiStrings.tr("Автор Boosty", "Boosty author") },
                        avatar = creator.avatar,
                        accent = accent,
                        actionText = if (isPinned) BystiStrings.tr("Открепить", "Unpin") else BystiStrings.tr("Закрепить", "Pin"),
                        actionEnabled = !state.isLoadingSubscriptions && state.subscriptionsError == null,
                        onAction = { viewModel.togglePin(creator) },
                        onClick = { onCreatorSelected(creator) }
                    )
                }
                if (state.hasNext) item {
                    BoostyGlassButton(
                        if (state.isLoadingMore) BystiStrings.tr("Загружаем…", "Loading…") else BystiStrings.tr("Показать ещё", "Show more"),
                        onClick = { viewModel.loadNextPage() },
                        accent = accent,
                        enabled = !state.isLoadingMore
                    )
                }
                if (!state.isSearching && state.error == null && remoteOnly.isEmpty() && state.remoteCreators.isNotEmpty()) {
                    item { Text(BystiStrings.tr("Все найденные авторы уже есть в вашей библиотеке.", "All found authors are already in your library."), color = BystiColors.TextSecondary) }
                }
            } else if (localMatches.isEmpty()) {
                item { Text(BystiStrings.tr("Закреплённых авторов пока нет.", "No pinned authors yet."), color = BystiColors.TextSecondary) }
            }
        }
    }
}

@Composable
private fun CreatorResultRow(
    name: String,
    subtitle: String,
    avatar: String?,
    accent: Color,
    actionText: String,
    actionEnabled: Boolean,
    onAction: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().height(94.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BoostyGlassCard(
            modifier = Modifier.weight(1f).fillMaxSize(),
            accent = accent,
            onClick = onClick
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CatalogImage(avatar, Modifier.size(64.dp).clip(CircleShape), maxWidth = 256, maxHeight = 256)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(name, color = BystiColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(subtitle, color = BystiColors.TextSecondary, fontSize = 12.sp, maxLines = 2)
                }
            }
        }
        if (actionText.isNotBlank()) {
            BoostyGlassButton(
                actionText,
                onAction,
                accent = accent,
                enabled = actionEnabled,
                minimumHeight = 54.dp
            )
        }
    }
}


interface RecentSearchDataSource {
    fun load(): List<String>
    fun save(query: String)
}

class RecentSearchStore(private val dataSource: RecentSearchDataSource) {
    constructor(context: android.content.Context) : this(SharedPreferencesRecentSearchDataSource(context))

    fun load(): List<String> = dataSource.load()
    fun save(query: String) = dataSource.save(query)
}

private class SharedPreferencesRecentSearchDataSource(context: android.content.Context) : RecentSearchDataSource {
    private val prefs = context.applicationContext.getSharedPreferences("bysti_search", android.content.Context.MODE_PRIVATE)
    override fun load(): List<String> = prefs.getString("recent_creator_queries", "")
        .orEmpty()
        .split("\n")
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .take(8)

    override fun save(query: String) {
        val normalized = query.trim().take(80)
        if (normalized.isBlank()) return
        val next = (listOf(normalized) + load().filterNot { it.equals(normalized, ignoreCase = true) }).take(8)
        prefs.edit().putString("recent_creator_queries", next.joinToString("\n")).apply()
    }
}
