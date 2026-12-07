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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.withFrameNanos
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CreatorFeedActivity : ComponentActivity() {
    private val creator by lazy(LazyThreadSafetyMode.NONE) {
        BoostyApiClient.Creator(
            blogUrl = intent.getStringExtra(CatalogContract.EXTRA_CREATOR_BLOG).orEmpty(),
            name = intent.getStringExtra(CatalogContract.EXTRA_CREATOR_NAME).orEmpty(),
            avatar = intent.getStringExtra(EXTRA_CREATOR_AVATAR),
            description = intent.getStringExtra(EXTRA_CREATOR_DESCRIPTION)
        )
    }

    private val factory by lazy(LazyThreadSafetyMode.NONE) {
        CreatorFeedViewModelFactory(
            DefaultCatalogRepository(BoostyApiClient(applicationContext)),
            creator.blogUrl,
            FavoriteCreatorsRepository(applicationContext),
            creator
        )
    }

    private var subscriptionFlowStarted = false
    private var creatorCoverUrl by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val settings = SettingsRepository(this)
        val accent = settings.accentColor(android.graphics.Color.rgb(255, 92, 0))
        window.decorView.background = BoostyBackgroundDrawable(this, settings.backgroundStyle(), accent)

        loadCreatorCover()

        setContent {
            val vm: CreatorFeedViewModel = viewModel(factory = factory)
            BystiTheme {
                CreatorFeedScreen(
                    viewModel = vm,
                    creator = creator,
                    coverUrl = creatorCoverUrl,
                    focusTitleSearch = intent.getBooleanExtra(EXTRA_FOCUS_TITLE_SEARCH, false),
                    accent = BystiColors.Accent,
                    onBack = { finish() },
                    onSubscribe = { openSubscriptionLevels() },
                    onOpenTags = {
                        getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit()
                            .putString("last_creator_blog", creator.blogUrl)
                            .putString("last_creator_name", creator.name)
                            .apply()
                        startActivity(Intent(this, ComposeTagsActivity::class.java))
                    },
                    onPlayVideo = { post, block -> playPostVideo(post, block) },
                    onOpenOfficialPost = { post -> openOfficialPost(post) },
                    onOpenCreatorVideos = {
                        getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit()
                            .putString("active_video_creator_blog", creator.blogUrl)
                            .putString("active_video_creator_name", creator.name)
                            .putString("last_creator_blog", creator.blogUrl)
                            .putString("last_creator_name", creator.name)
                            .apply()
                        startActivity(Intent(this, ComposeCatalogActivity::class.java)
                            .putExtra(CatalogContract.EXTRA_CREATOR_BLOG, creator.blogUrl)
                            .putExtra(CatalogContract.EXTRA_CREATOR_NAME, creator.name))
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (subscriptionFlowStarted) {
            subscriptionFlowStarted = false
            runCatching {
                androidx.lifecycle.ViewModelProvider(this, factory)
                    .get(CreatorFeedViewModel::class.java)
                    .refreshCreatorStatus()
            }
        }
    }

    private fun loadCreatorCover() {
        val blog = creator.blogUrl.trim().trim('/')
        if (blog.isBlank()) return
        Thread {
            val cover = runCatching {
                BoostyApiClient(applicationContext).blogCoverUrl(blog)
            }.getOrNull()
            if (!cover.isNullOrBlank()) {
                runOnUiThread { creatorCoverUrl = cover }
            }
        }.start()
    }

    private fun openSubscriptionLevels() {
        subscriptionFlowStarted = true
        startActivity(Intent(this, SubscriptionLevelsActivity::class.java)
            .putExtra(SubscriptionLevelsActivity.EXTRA_CREATOR_BLOG, creator.blogUrl)
            .putExtra(SubscriptionLevelsActivity.EXTRA_CREATOR_NAME, creator.name)
            .putExtra(SubscriptionLevelsActivity.EXTRA_CREATOR_AVATAR, creator.avatar))
    }

    private fun openOfficialPost(post: CreatorPost) {
        val url = "https://boosty.to/${post.blogUrl}/posts/${Uri.encode(post.id)}"
        startActivity(Intent(this, BoostyWebActivity::class.java)
            .putExtra(BoostyWebActivity.EXTRA_START_URL, url))
    }

    private fun playPostVideo(post: CreatorPost, block: CreatorPostBlock.Video) {
        val first = block.variants.firstOrNull() ?: return
        val video = BoostyApiClient.Video(
            id = creatorVideoMediaId(post, block), postId = post.id, blogUrl = post.blogUrl, creator = post.authorName,
            title = post.title,
            description = post.blocks.filterIsInstance<CreatorPostBlock.Text>().joinToString("\n") { it.value },
            preview = post.coverImageUrl ?: block.preview, streamUrl = first.url, date = post.createdAtSeconds ?: 0L,
            duration = block.durationSeconds, access = post.requiredLevelName,
            streamCandidates = block.variants.map { it.url }, streamVariants = block.variants
        )
        VideoLaunch.play(this, video, 0L, listOf(video))
    }
    companion object {
        const val EXTRA_CREATOR_AVATAR = "tv.boosty.app.extra.CREATOR_AVATAR"
        const val EXTRA_CREATOR_DESCRIPTION = "tv.boosty.app.extra.CREATOR_DESCRIPTION"
        const val EXTRA_FOCUS_TITLE_SEARCH = "tv.boosty.app.extra.FOCUS_TITLE_SEARCH"
    }
}

@Composable
private fun CreatorFeedScreen(
    viewModel: CreatorFeedViewModel,
    creator: BoostyApiClient.Creator,
    coverUrl: String?,
    focusTitleSearch: Boolean,
    accent: Color,
    onBack: () -> Unit,
    onSubscribe: () -> Unit,
    onOpenTags: () -> Unit,
    onPlayVideo: (CreatorPost, CreatorPostBlock.Video) -> Unit,
    onOpenOfficialPost: (CreatorPost) -> Unit,
    onOpenCreatorVideos: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedPost by remember { mutableStateOf<CreatorPost?>(null) }
    var titleQuery by remember { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    var showSearch by remember { mutableStateOf(focusTitleSearch) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val visiblePosts = remember(state.posts, titleQuery) {
        val query = titleQuery.trim()
        if (query.isEmpty()) state.posts
        else state.posts.filter { it.title.contains(query, ignoreCase = true) }
    }
    BackHandler(enabled = selectedPost != null) { selectedPost = null }
    LaunchedEffect(showSearch) {
        if (showSearch) {
            withFrameNanos { }
            withFrameNanos { }
            runCatching { searchFocus.requestFocus() }
        }
    }

    val headerCover = state.creatorCoverUrl
        ?: coverUrl?.takeIf { it.startsWith("https://") }
        ?: state.posts.firstNotNullOfOrNull { it.coverImageUrl }

    val currentPost = selectedPost
    if (currentPost != null) {
        CreatorPostDetailScreen(
            post = currentPost,
            accent = accent,
            onBack = { selectedPost = null },
            onPlayVideo = { block -> onPlayVideo(currentPost, block) },
            onOpenOfficialPost = { onOpenOfficialPost(currentPost) }
        )
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = BystiDimens.ContentPadding, vertical = 14.dp)) {
        BystiPageHeader(
            title = BystiStrings.tr("Автор", "Author"),
            subtitle = BystiStrings.tr("Публикации и видео", "Posts and videos"),
            trailing = { BystiPillButton(BystiStrings.tr("Назад", "Back"), onBack, accent = accent, icon = BystiIcon.Back) }
        )

        val rawDescription = creator.description.orEmpty()
        val cleanedDescription = cleanBoostyDescription(rawDescription)
        val description = (if (cleanedDescription.isNotBlank()) cleanedDescription
            else rawDescription.takeUnless { it.trimStart().startsWith("[") || it.trimStart().startsWith("{") }.orEmpty())
            .replace(Regex("\\s+"), " ").trim()

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .padding(top = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.verticalGradient(listOf(BystiColors.SurfaceElevated, BystiColors.Surface)))
        ) {
            if (!headerCover.isNullOrBlank()) {
                BystiArtwork(headerCover, Modifier.fillMaxSize(), maxWidth = 960, maxHeight = 360)
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to Color(0xF20A0A0C),
                        0.55f to Color(0xA60A0A0C),
                        1f to Color(0x660A0A0C)
                    )
                )
            )
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!creator.avatar.isNullOrBlank()) {
                    CatalogImage(
                        creator.avatar,
                        Modifier.size(48.dp).clip(CircleShape).border(1.5.dp, accent, CircleShape),
                        maxWidth = 256, maxHeight = 256
                    )
                } else {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(creator.name.firstOrNull()?.uppercase() ?: "A", color = accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        creator.name.ifBlank { "Автор Boosty" },
                        color = BystiColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (description.isNotBlank()) {
                        Text(description, color = BystiColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    when {
                        state.subscriptionKnown && state.isSubscribed -> Text(BystiStrings.tr("✓ Подписка активна", "✓ Subscription active"), color = BystiColors.Success, fontSize = 11.sp, maxLines = 1)
                        state.subscriptionKnown && state.isPinned -> Text(BystiStrings.tr("Закреплён", "Pinned"), color = BystiColors.Warning, fontSize = 11.sp, maxLines = 1)
                        state.subscriptionError != null -> Text(BystiStrings.tr("Статус не обновлён", "Status not updated"), color = BystiColors.Warning, fontSize = 11.sp, maxLines = 1)
                        !state.subscriptionKnown -> Text(BystiStrings.tr("Проверяем подписку…", "Checking subscription…"), color = BystiColors.TextSecondary, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CreatorMiniAction(
                text = if (state.subscriptionKnown && state.isSubscribed) BystiStrings.tr("Подписка", "Subscribed") else BystiStrings.tr("Подписаться", "Subscribe"),
                icon = BystiIcon.User,
                enabled = !state.subscriptionKnown || !state.isSubscribed,
                emphasized = true,
                onClick = onSubscribe
            )
            if (state.subscriptionKnown && !state.isSubscribed) {
                CreatorMiniAction(text = if (state.isPinned) BystiStrings.tr("Открепить", "Unpin") else BystiStrings.tr("Закрепить", "Pin"), icon = BystiIcon.Check, onClick = { viewModel.togglePin() })
            }
            CreatorMiniAction(text = BystiStrings.tr("Теги", "Tags"), icon = BystiIcon.Catalog, onClick = onOpenTags)
            CreatorMiniAction(text = BystiStrings.tr("Видео", "Videos"), icon = BystiIcon.Play, onClick = onOpenCreatorVideos)
            CreatorMiniAction(
                text = BystiStrings.tr("Поиск", "Search"), icon = BystiIcon.Search, emphasized = showSearch,
                onClick = {
                    if (showSearch) { showSearch = false; titleQuery = ""; keyboard?.hide() } else showSearch = true
                }
            )
        }

        if (showSearch) {
            OutlinedTextField(
                value = titleQuery,
                onValueChange = { titleQuery = it },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp).focusRequester(searchFocus),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                label = { Text("Поиск по названию видео") },
                placeholder = { Text("Введите часть названия") }
            )
        }

        when {
            state.isLoading && state.posts.isEmpty() -> BystiLoadingState("Загружаем публикации автора…")
            state.error != null && state.posts.isEmpty() -> BystiMessageState(
                title = BystiStrings.tr("Не удалось загрузить публикации", "Could not load posts"),
                message = state.error.orEmpty(),
                actionText = BystiStrings.tr("Повторить", "Retry"),
                onAction = { viewModel.refresh() }
            )
            state.posts.isEmpty() -> BystiMessageState(title = BystiStrings.tr("Публикаций не найдено", "No posts found"), message = BystiStrings.tr("У автора пока нет доступных публикаций.", "This author has no available posts yet."))
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = BystiDimens.CardWidth),
                modifier = Modifier.fillMaxSize().padding(top = 8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(BystiDimens.CardGap),
                verticalArrangement = Arrangement.spacedBy(BystiDimens.CardGap)
            ) {
                if (visiblePosts.isEmpty() && titleQuery.isNotBlank()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text("По запросу «$titleQuery» ничего не найдено.", color = BystiColors.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 16.dp))
                    }
                }
                items(visiblePosts, key = { it.id }) { post ->
                    CreatorPostCard(post = post, accent = accent, onClick = { selectedPost = post })
                }
                if (state.error != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Text(state.error.orEmpty(), color = BystiColors.Warning, fontSize = 13.sp)
                            BoostyGlassButton(BystiStrings.tr("Повторить", "Retry"), { viewModel.retry() }, accent = accent)
                        }
                    }
                }
                if (state.hasNext) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            BoostyGlassButton(
                                if (state.isLoadingMore) "Загружаем…" else BystiStrings.tr("Загрузить ещё", "Load more"),
                                { viewModel.loadNextPage() },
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

@Composable
private fun CreatorMiniAction(
    text: String,
    icon: BystiIcon,
    onClick: () -> Unit,
    enabled: Boolean = true,
    emphasized: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(999.dp)
    val tint = when {
        !enabled -> BystiColors.TextDisabled
        emphasized || focused -> BystiColors.AccentHover
        else -> BystiColors.TextSecondary
    }
    Row(
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (focused) BystiColors.SurfaceElevated else BystiColors.Surface.copy(alpha = 0.88f))
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    focused -> BystiColors.TextPrimary
                    emphasized -> BystiColors.Accent.copy(alpha = 0.50f)
                    else -> Color.White.copy(alpha = 0.10f)
                },
                shape = shape
            )
            .clickable(enabled = enabled, role = Role.Button, indication = null, interactionSource = remember { MutableInteractionSource() }, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BystiIconView(icon = icon, tint = tint, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(5.dp))
        Text(text, color = if (enabled) BystiColors.TextPrimary else BystiColors.TextDisabled, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun CreatorPostCard(
    post: CreatorPost,
    accent: Color,
    onClick: () -> Unit
) {
    val preview = post.coverImageUrl ?: post.blocks.firstNotNullOfOrNull {
        when (it) {
            is CreatorPostBlock.Image -> it.url
            is CreatorPostBlock.Video -> it.preview
            else -> null
        }
    }
    val summary = post.blocks.firstNotNullOfOrNull {
        when (it) {
            is CreatorPostBlock.Text -> it.value
            is CreatorPostBlock.ListText -> it.value
            else -> null
        }
    }.orEmpty()
    val videoBlock = post.blocks.filterIsInstance<CreatorPostBlock.Video>().firstOrNull()
    val available = post.access == CreatorPostAccess.AVAILABLE
    val subtitle = buildString {
        append(postKindLabel(post.kind))
        val date = postDate(post.createdAtSeconds)
        if (date != "дата не указана") append(" • ").append(date)
    }

    Column {
        BystiMediaCard(
            title = post.title.ifBlank { BystiStrings.tr("Публикация", "Post") },
            subtitle = if (!available) (post.requiredLevelName?.let { "Уровень: $it" } ?: "По подписке") else subtitle,
            imageUrl = if (available) preview else preview,
            onClick = onClick,
            accent = accent,
            badge = if (videoBlock != null) "ВИДЕО" else postKindLabel(post.kind),
            badgeColor = if (!available) BystiColors.Warning else accent,
            duration = videoBlock?.durationSeconds?.let { secs ->
                val m = secs / 60; val s = secs % 60; "%d:%02d".format(m, s)
            },
            progress = videoBlock?.let { vp ->
                // best-effort: no direct progress here; WatchProgressBadge shown on art not supported by BystiMediaCard
                null
            },
            width = null
        )
        if (summary.isNotBlank() && available) {
            Text(
                text = summary,
                color = BystiColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp)
            )
        }
    }
}

@Composable
private fun CreatorPostDetailScreen(
    post: CreatorPost,
    accent: Color,
    onBack: () -> Unit,
    onPlayVideo: (CreatorPostBlock.Video) -> Unit,
    onOpenOfficialPost: () -> Unit
) {
    val preview = post.coverImageUrl
        ?: post.blocks.filterIsInstance<CreatorPostBlock.Video>().firstNotNullOfOrNull { it.preview }
    val description = post.blocks.mapNotNull { block ->
        when (block) {
            is CreatorPostBlock.Text -> block.value
            is CreatorPostBlock.ListText -> block.value
            else -> null
        }
    }.filter(String::isNotBlank).joinToString("\n\n")
    val playableVideo = post.blocks.filterIsInstance<CreatorPostBlock.Video>().firstOrNull { it.variants.isNotEmpty() }

    Column(Modifier.fillMaxSize().padding(horizontal = BystiDimens.ContentPadding, vertical = 14.dp)) {
        BystiPageHeader(
            title = BystiStrings.tr("Публикация", "Post"),
            subtitle = post.authorName,
            trailing = {
                BystiPillButton(BystiStrings.tr("К ленте", "Back to feed"), onBack, accent = accent, icon = BystiIcon.Back)
            }
        )
        if (post.access != CreatorPostAccess.AVAILABLE) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (post.access == CreatorPostAccess.RESTRICTED) BystiStrings.tr("Эта публикация доступна по подписке", "This post is available by subscription") else BystiStrings.tr("Boosty не подтвердил доступ к публикации", "Boosty did not confirm access to this post"),
                        color = BystiColors.Warning, fontSize = 18.sp
                    )
                    post.requiredLevelName?.let {
                        Text(BystiStrings.tr("Необходимый уровень: $it", "Required level: $it"), color = BystiColors.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                    BoostyGlassButton(BystiStrings.tr("Открыть оригинал на Boosty", "Open original on Boosty"), onOpenOfficialPost, Modifier.padding(top = 16.dp), accent)
                }
            }
            return
        }
        Row(Modifier.fillMaxSize().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(0.48f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (preview != null) {
                    BystiArtwork(
                        preview,
                        Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(14.dp)),
                        maxWidth = 1280,
                        maxHeight = 720
                    )
                } else {
                    Box(
                        Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(14.dp))
                            .background(BystiColors.SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(BystiStrings.tr("Превью отсутствует", "No preview"), color = BystiColors.TextSecondary, fontSize = 14.sp)
                    }
                }
            }
            Column(Modifier.weight(0.52f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(post.title, color = BystiColors.TextPrimary, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${post.authorName} • ${postDate(post.createdAtSeconds)}", color = BystiColors.TextSecondary, fontSize = 13.sp)
                if (description.isNotBlank()) {
                    Text(description, color = BystiColors.TextSecondary, fontSize = 15.sp, lineHeight = 21.sp,
                        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()))
                } else Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (playableVideo != null) {
                        BoostyGlassButton(BystiStrings.tr("► Смотреть видео", "► Watch video"), { onPlayVideo(playableVideo) }, Modifier.weight(1f),
                            accent = accent, minimumHeight = 48.dp, textSize = 14.sp,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp))
                    }
                    BoostyGlassButton(BystiStrings.tr("Открыть оригинал на Boosty", "Open original on Boosty"), onOpenOfficialPost, Modifier.weight(1f),
                        accent = accent, minimumHeight = 48.dp, textSize = 13.sp,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp))
                }
            }
        }
    }
}

private fun creatorVideoMediaId(post: CreatorPost, block: CreatorPostBlock.Video): String =
    block.mediaId.ifBlank {
        val ordinal = post.blocks.takeWhile { it !== block }.count { it is CreatorPostBlock.Video }
        if (ordinal == 0) "${post.blogUrl}:${post.id}"
        else "${post.blogUrl}:${post.id}:video:$ordinal"
    }

private fun postKindLabel(kind: CreatorPostKind): String = when (kind) {
    CreatorPostKind.VIDEO -> BystiStrings.tr("ВИДЕО", "VIDEO")
    CreatorPostKind.IMAGE -> BystiStrings.tr("ФОТО", "PHOTO")
    CreatorPostKind.TEXT -> BystiStrings.tr("ТЕКСТ", "TEXT")
    CreatorPostKind.AUDIO -> BystiStrings.tr("АУДИО", "AUDIO")
    CreatorPostKind.FILE -> BystiStrings.tr("ФАЙЛ", "FILE")
    CreatorPostKind.MIXED -> BystiStrings.tr("СМЕШАННАЯ", "MIXED")
    CreatorPostKind.OTHER -> BystiStrings.tr("ПУБЛИКАЦИЯ", "POST")
}

private fun postDate(timestamp: Long?): String {
    if (timestamp == null || timestamp <= 0L) return "дата не указана"
    return SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        .format(Date(if (timestamp < 10_000_000_000L) timestamp * 1000 else timestamp))
}
