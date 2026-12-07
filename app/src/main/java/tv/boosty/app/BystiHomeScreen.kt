@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package tv.boosty.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Everything the BYSTI home screen needs, independent of the activity plumbing. */
data class BystiHomeState(
    val accountName: String = "",
    val videos: List<BoostyApiClient.Video> = emptyList(),
    val creators: List<BoostyApiClient.Creator> = emptyList(),
    val isLoading: Boolean = false,
    val sessionSaved: Boolean = false,
    val message: String? = null
)

/**
 * BYSTI TV home: left navigation rail, cinematic hero, "continue watching" row
 * and the newest videos of subscribed creators. Motion is limited to a 130 ms
 * scale on focused cards.
 */
@Composable
fun BystiHomeScreen(
    state: BystiHomeState,
    onHome: () -> Unit,
    onCatalog: () -> Unit,
    onSubscriptions: () -> Unit,
    onLive: () -> Unit,
    onSearch: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onPlay: (BoostyApiClient.Video, List<BoostyApiClient.Video>) -> Unit,
    onOpenAuthor: (BoostyApiClient.Video) -> Unit,
    onOpenCreator: (BoostyApiClient.Creator) -> Unit,
    onSignIn: () -> Unit,
    onPhoneLogin: () -> Unit,
    onPairPhone: () -> Unit,
    accent: Color = BystiColors.Accent
) {
    val context = LocalContext.current
    val watchRepository = remember(context) { WatchProgressRepository.get(context) }
    val progressMap by watchRepository.progress.collectAsStateWithLifecycle()
    val heroPlayFocus = remember { FocusRequester() }
    val firstCardFocus = remember { FocusRequester() }
    val firstAuthorFocus = remember { FocusRequester() }

    val historyVideos = remember(context) {
        runCatching { SharedPreferencesHistoryRepository(context).load() }.getOrDefault(emptyList())
    }
    val savedQueue = remember(state.videos, state.creators, state.isLoading, state.message) {
        PersonalLibraryRepository.get(context).queue()
    }
    val continueWatching = remember(state.videos, historyVideos, progressMap) {
        (state.videos + historyVideos)
            .distinctBy { it.id }
            .mapNotNull { video ->
                progressMap[video.id]
                    ?.takeIf { it.positionMs > 4_000L || it.completed }
                    ?.let { video to it }
            }
            .sortedByDescending { it.second.lastViewedAtMs }
            .take(12)
    }
    val continueIds = continueWatching.mapTo(mutableSetOf()) { it.first.id }

    val featured = state.videos.firstOrNull()
    val fresh = state.videos
        .filter { it.id != featured?.id && it.id !in continueIds }
        .take(24)
    val freshFirst = fresh.take(12)
    val freshMore = fresh.drop(12)
    val homeListState = rememberLazyListState()

    Row(modifier = Modifier.fillMaxSize()) {
        BystiSidebar(
            active = BystiSection.Home,
            accountName = state.accountName,
            focusActive = true,
            onSelect = { section ->
                when (section) {
                    BystiSection.Home -> onHome()
                    BystiSection.Catalog -> onCatalog()
                    BystiSection.Subscriptions -> onSubscriptions()
                    BystiSection.Live -> onLive()
                    BystiSection.Search -> onSearch()
                    BystiSection.History -> onHistory()
                    BystiSection.Settings -> onSettings()
                }
            }
        )
        Box(Modifier.width(1.dp).fillMaxHeight().background(BystiColors.Divider))
        LazyColumn(
            state = homeListState,
            modifier = Modifier
                .weight(1f)
                .fillMaxSize(),
            // Extra end padding also acts as an overscan-safe margin on TVs that
            // crop a few percent of the panel in 16:9 mode.
            contentPadding = PaddingValues(start = 30.dp, end = 44.dp, top = 22.dp, bottom = 34.dp)
        ) {
            item {
            BystiPageHeader(
                title = BystiStrings.tr("Главная", "Home"),
                subtitle = BystiStrings.tr("Новое от ваших авторов и продолжение просмотра", "New from your authors and continue watching")
            )
            }
            item { Spacer(Modifier.height(16.dp)) }
            item {
            if (featured != null) {
                BystiHero(
                    video = featured,
                    accent = accent,
                    playFocus = heroPlayFocus,
                    downFocus = when {
                        state.creators.isNotEmpty() -> firstAuthorFocus
                        continueWatching.isNotEmpty() -> firstCardFocus
                        fresh.isNotEmpty() -> firstCardFocus
                        else -> null
                    },
                    onPlay = { onPlay(featured, state.videos) },
                    onDetails = { onOpenAuthor(featured) },
                    onResumeQueue = savedQueue?.let { queue ->
                        {
                            queue.items.getOrNull(queue.index)?.let { video ->
                                VideoLaunch.play(context, video, queue.positionMs, queue.items)
                            }
                        }
                    }
                )
            } else {
                BystiWelcomePanel(
                    state = state,
                    accent = accent,
                    onSignIn = onSignIn,
                    onPhoneLogin = onPhoneLogin,
                    onPairPhone = onPairPhone
                )
            }

            }
            item {
            if (state.creators.isNotEmpty()) {
                Spacer(Modifier.height(26.dp))
                HomeSection(title = BystiStrings.tr("Ваши авторы", "Your authors")) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                    // Two author banners share the visible row; the width is capped
                    // by the design size so wide screens do not stretch them.
                    val bannerWidth = ((maxWidth - BystiDimens.CardGap) / 2)
                        .coerceAtMost(BystiDimens.CardWidth * 2.05f)
                    LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(BystiDimens.CardGap),
                    contentPadding = PaddingValues(end = 12.dp)
                ) {
                    itemsIndexed(state.creators, key = { _, creator -> creator.blogUrl }) { index, creator ->
                        val fallbackPreview = state.videos.firstOrNull {
                            it.blogUrl.trimEnd('/').equals(creator.blogUrl.trimEnd('/'), ignoreCase = true)
                        }?.preview
                        val count = state.videos.count {
                            it.blogUrl.trimEnd('/').equals(creator.blogUrl.trimEnd('/'), ignoreCase = true)
                        }
                        BystiAuthorBanner(
                            creator = creator,
                            coverUrl = creator.coverUrl,
                            fallbackPreview = fallbackPreview,
                            videoCount = count,
                            accent = accent,
                            width = bannerWidth,
                            modifier = if (index == 0) {
                                Modifier
                                    .focusRequester(firstAuthorFocus)
                                    .focusProperties { up = heroPlayFocus }
                            } else {
                                Modifier
                            },
                            onOpen = { onOpenCreator(creator) }
                        )
                    }
                    }
                    }
                }
            }

            }
            item {
            if (continueWatching.isNotEmpty()) {
                Spacer(Modifier.height(26.dp))
                HomeSection(title = BystiStrings.tr("Продолжить просмотр", "Continue watching")) {
                    LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(BystiDimens.CardGap),
                    contentPadding = PaddingValues(end = 12.dp)
                ) {
                    itemsIndexed(continueWatching, key = { _, item -> item.first.id }) { index, item ->
                        val (video, record) = item
                        val fraction = when {
                            record.completed -> 1f
                            record.durationMs > 0L -> record.positionMs.toFloat() / record.durationMs
                            else -> 0.04f
                        }
                        BystiMediaCard(
                            title = video.displayTitle(),
                            subtitle = listOfNotNull(
                                video.creator.takeIf { it.isNotBlank() },
                                if (record.completed) BystiStrings.tr("Просмотрено", "Watched") else formatWatchPosition(record.positionMs)
                            ).joinToString(" · "),
                            imageUrl = video.preview,
                            accent = accent,
                            duration = video.duration?.takeIf { it > 0 }?.let(::formatDuration),
                            progress = fraction,
                            badge = if (record.completed) BystiStrings.tr("ПРОСМОТРЕНО", "WATCHED") else null,
                            badgeColor = if (record.completed) BystiColors.AccentPressed else accent,
                            modifier = if (index == 0) {
                                Modifier
                                    .focusRequester(firstCardFocus)
                                    .then(
                                        if (state.creators.isEmpty()) {
                                            Modifier.focusProperties { up = heroPlayFocus }
                                        } else {
                                            Modifier
                                        }
                                    )
                            } else {
                                Modifier
                            },
                            onClick = {
                                // The video may come from history and be absent from the
                                // current feed; keep it first so the player opens it.
                                onPlay(video, (listOf(video) + state.videos).distinctBy { it.id })
                            }
                        )
                    }
                    }
                }
            }

            }
            item {
            if (freshFirst.isNotEmpty()) {
                Spacer(Modifier.height(26.dp))
                HomeSection(title = BystiStrings.tr("Новое у ваших авторов", "New from your authors")) {
                    LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(BystiDimens.CardGap),
                    contentPadding = PaddingValues(end = 12.dp)
                ) {
                    itemsIndexed(freshFirst, key = { _, video -> video.id }) { index, video ->
                        val isFirstRow = continueWatching.isEmpty() && index == 0
                        BystiMediaCard(
                            title = video.displayTitle(),
                            subtitle = listOfNotNull(
                                video.creator.takeIf { it.isNotBlank() },
                                formatDate(video.date)
                            ).joinToString(" · "),
                            imageUrl = video.preview,
                            accent = accent,
                            duration = video.duration?.takeIf { it > 0 }?.let(::formatDuration),
                            badge = if (video.access?.contains("subscriber", ignoreCase = true) == true) {
                                BystiStrings.tr("ПО ПОДПИСКЕ", "SUBSCRIPTION")
                            } else {
                                null
                            },
                            modifier = if (isFirstRow) {
                                Modifier
                                    .focusRequester(firstCardFocus)
                                    .then(
                                        if (state.creators.isEmpty()) {
                                            Modifier.focusProperties { up = heroPlayFocus }
                                        } else {
                                            Modifier
                                        }
                                    )
                            } else {
                                Modifier
                            },
                            onClick = { onPlay(video, state.videos) }
                        )
                    }
                    }
                }
            }

            }
            item {
            if (freshMore.isNotEmpty()) {
                Spacer(Modifier.height(26.dp))
                HomeSection(title = BystiStrings.tr("Ещё у ваших авторов", "More from your authors")) {
                    LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(BystiDimens.CardGap),
                    contentPadding = PaddingValues(end = 12.dp)
                ) {
                    items(freshMore, key = { it.id }) { video ->
                        BystiMediaCard(
                            title = video.displayTitle(),
                            subtitle = listOfNotNull(
                                video.creator.takeIf { it.isNotBlank() },
                                formatDate(video.date)
                            ).joinToString(" · "),
                            imageUrl = video.preview,
                            accent = accent,
                            duration = video.duration?.takeIf { it > 0 }?.let(::formatDuration),
                            onClick = { onPlay(video, state.videos) }
                        )
                    }
                    }
                }
            }

            }
            item {
            if (state.isLoading) {
                Spacer(Modifier.height(24.dp))
                BystiLoadingState(BystiStrings.tr("Обновляем ленту…", "Refreshing feed…"), modifier = Modifier.height(110.dp))
            }
            }
        }
    }
}

@Composable
private fun HomeSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var hadFocus by remember { mutableStateOf(false) }
    Column(
        modifier
            .bringIntoViewRequester(requester)
            .onFocusChanged { focus ->
                if (focus.hasFocus && !hadFocus) {
                    hadFocus = true
                    // Wait a moment before scrolling. Focus can pass through the
                    // section on its way to the sidebar; scrolling in that case
                    // made the previous row jump and clip at the screen edge.
                    scope.launch {
                        delay(160)
                        if (hadFocus) runCatching { requester.bringIntoView() }
                    }
                } else if (!focus.hasFocus) {
                    hadFocus = false
                }
            }
    ) {
        BystiSectionHeader(title)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun BystiHero(
    video: BoostyApiClient.Video,
    accent: Color,
    playFocus: FocusRequester,
    downFocus: FocusRequester?,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    onResumeQueue: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(18.dp)
    val heroRequester = remember { BringIntoViewRequester() }
    val heroScope = rememberCoroutineScope()
    fun bringHeroIntoView() {
        heroScope.launch { runCatching { heroRequester.bringIntoView() } }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(304.dp)
            .bringIntoViewRequester(heroRequester)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(BystiColors.SurfaceElevated, BystiColors.Surface)
                )
            )
    ) {
        CatalogImage(
            url = video.preview,
            modifier = Modifier.fillMaxSize(),
            maxWidth = 1280,
            maxHeight = 720
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color(0xF20A0A0C),
                        0.52f to Color(0x990A0A0C),
                        1f to Color(0x1F0A0A0C)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.55f to Color(0x520A0A0C),
                        1f to Color(0xE60A0A0C)
                    )
                )
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(22.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BystiChip(text = BystiStrings.tr("Новое", "New"), background = accent)
            video.duration?.takeIf { it > 0 }?.let {
                BystiChip(text = formatDuration(it))
            }
            if (video.access?.contains("subscriber", ignoreCase = true) == true) {
                BystiChip(
                    text = BystiStrings.tr("Для подписчиков", "Subscribers only"),
                    background = Color.Black.copy(alpha = 0.58f),
                    textColor = BystiColors.Warning
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.66f)
                .padding(start = 28.dp, end = 20.dp, bottom = 26.dp)
        ) {
            Text(
                text = video.displayTitle(),
                color = BystiColors.TextPrimary,
                fontSize = 28.sp,
                lineHeight = 40.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(7.dp))
            Text(
                text = listOfNotNull(
                    video.creator.takeIf { it.isNotBlank() },
                    formatDate(video.date)
                ).joinToString("  ·  "),
                color = BystiColors.TextSecondary,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BystiPillButton(
                    text = BystiStrings.tr("Смотреть", "Watch"),
                    onClick = onPlay,
                    modifier = Modifier
                        .focusRequester(playFocus)
                        .onFocusChanged { if (it.isFocused) bringHeroIntoView() }
                        .then(
                            if (downFocus != null) {
                                Modifier.focusProperties { down = downFocus }
                            } else {
                                Modifier
                            }
                        ),
                    accent = accent,
                    primary = true,
                    icon = BystiIcon.Play
                )
                BystiPillButton(
                    text = BystiStrings.tr("Подробнее", "Details"),
                    onClick = onDetails,
                    modifier = Modifier.onFocusChanged { if (it.isFocused) bringHeroIntoView() },
                    accent = accent,
                    icon = BystiIcon.ChevronRight
                )
                if (onResumeQueue != null) {
                    BystiPillButton(
                        text = BystiStrings.tr("Продолжить очередь", "Resume queue"),
                        onClick = onResumeQueue,
                        modifier = Modifier.onFocusChanged { if (it.isFocused) bringHeroIntoView() },
                        accent = accent,
                        icon = BystiIcon.Play
                    )
                }
            }
        }
    }
}

@Composable
private fun BystiWelcomePanel(
    state: BystiHomeState,
    accent: Color,
    onSignIn: () -> Unit,
    onPhoneLogin: () -> Unit,
    onPairPhone: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(BystiColors.Surface)
            .padding(horizontal = 34.dp, vertical = 36.dp)
    ) {
        Text(
            text = BystiStrings.tr("Добро пожаловать в BYSTI TV", "Welcome to BYSTI TV"),
            color = BystiColors.TextPrimary,
            fontSize = 25.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                state.isLoading -> BystiStrings.tr("Загружаем ленту…", "Loading feed…")
                state.message != null -> state.message
                state.sessionSaved -> BystiStrings.tr("Не удалось загрузить ленту. Попробуйте обновить.", "Could not load the feed. Try refreshing.")
                else -> BystiStrings.tr("Войдите в Boosty, чтобы увидеть ленту авторов и продолжить просмотр.", "Sign in to Boosty to see your authors and continue watching.")
            },
            color = BystiColors.TextSecondary,
            fontSize = 15.sp,
            lineHeight = 22.sp
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BystiPillButton(
                text = if (state.sessionSaved) BystiStrings.tr("Обновить", "Refresh") else BystiStrings.tr("Войти по телефону", "Sign in by phone"),
                onClick = if (state.sessionSaved) onSignIn else onPhoneLogin,
                accent = accent,
                primary = true,
                icon = if (state.sessionSaved) BystiIcon.Refresh else BystiIcon.User
            )
            if (!state.sessionSaved) {
                BystiPillButton(
                    text = "QR-вход",
                    onClick = onPairPhone,
                    accent = accent,
                    icon = BystiIcon.Wifi
                )
            }
        }
    }
}

@Composable
private fun BystiAuthorBanner(
    creator: BoostyApiClient.Creator,
    coverUrl: String?,
    fallbackPreview: String?,
    videoCount: Int,
    accent: Color,
    modifier: Modifier = Modifier,
    width: Dp = BystiDimens.CardWidth * 2.05f,
    onOpen: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)

    Box(
        modifier = Modifier
            .width(width)
            .height(142.dp)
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
            // A video poster is 16:9, so fit it instead of cropping it into a wide strip.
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
                    0f to Color(0xF20A0A0C),
                    0.58f to Color(0x990A0A0C),
                    1f to Color(0x330A0A0C)
                )
            )
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0x22000000),
                    0.5f to Color(0x66000000),
                    1f to Color(0xD9000000)
                )
            )
        )

        Box(
            modifier = modifier
                .fillMaxSize()
                .onFocusChanged { focused = it.isFocused }
                .bystiNeonRing(focused = focused, accent = accent, cornerRadius = 16.dp)
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color = if (focused) accent else Color.White.copy(alpha = 0.12f),
                    shape = shape
                )
                .clickable(
                    role = Role.Button,
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onOpen
                )
        )

        Row(
            modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!creator.avatar.isNullOrBlank()) {
                CatalogImage(
                    url = creator.avatar,
                    modifier = Modifier.size(42.dp).clip(CircleShape).border(1.5.dp, accent, CircleShape),
                    maxWidth = 256,
                    maxHeight = 256
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.17f))
                        .border(1.5.dp, accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        creator.name.firstOrNull()?.uppercase() ?: "B",
                        color = accent,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = creator.name.ifBlank { BystiStrings.tr("Автор Boosty", "Boosty author") },
                    color = BystiColors.TextPrimary,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (videoCount > 0) BystiStrings.tr("$videoCount видео в ленте", "$videoCount videos") else BystiStrings.tr("Автор Boosty", "Boosty author"),
                    color = BystiColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }
    }
}

private fun formatDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun formatDate(timestamp: Long): String {
    if (timestamp <= 0) return ""
    val millis = if (timestamp < 10_000_000_000L) timestamp * 1000 else timestamp
    return SimpleDateFormat("d MMMM", Locale(if (BystiRuntime.language == "en") "en" else "ru")).format(Date(millis))
}
