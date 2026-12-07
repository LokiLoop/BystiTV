package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

class ComposeTagsActivity : ComponentActivity() {
    private val viewModelFactory by lazy(LazyThreadSafetyMode.NONE) {
        TagsViewModelFactory(
            SharedPreferencesTagsRepository(
                applicationContext,
                BoostyApiClient(applicationContext)
            )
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

        setContent {
            val tagsViewModel: TagsViewModel = viewModel(factory = viewModelFactory)
            BystiTheme {
                BystiAppFrame(section = BystiSection.Catalog) {
                    TagsScreen(
                        viewModel = tagsViewModel,
                        accent = BystiColors.Accent,
                        onBack = { finish() },
                        onOpenSubscriptions = {
                            startActivity(Intent(this@ComposeTagsActivity, ComposeSubscriptionsActivity::class.java))
                        },
                        onTagSelected = { blog, creatorName, tag ->
                            startActivity(
                                Intent(this@ComposeTagsActivity, ComposeCatalogActivity::class.java)
                                    .putExtra(CatalogContract.EXTRA_MODE, "creator")
                                    .putExtra(CatalogContract.EXTRA_CREATOR_BLOG, blog)
                                    .putExtra(CatalogContract.EXTRA_CREATOR_NAME, creatorName)
                                    .putExtra(CatalogContract.EXTRA_TAG_ID, tag.id)
                                    .putExtra(CatalogContract.EXTRA_TAG_TITLE, "# ${tag.title}")
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TagsScreen(
    viewModel: TagsViewModel,
    accent: Color,
    onBack: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onTagSelected: (String, String, BoostyApiClient.Tag) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val firstTag = remember { FocusRequester() }

    LaunchedEffect(state.tags) {
        if (state.tags.isNotEmpty()) runCatching { firstTag.requestFocus() }
    }
    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 22.dp)) {
        BystiPageHeader(
            title = if (state.creatorName.isNullOrBlank()) BystiStrings.tr("Теги", "Tags") else BystiStrings.tr("Теги · ${state.creatorName}", "Tags · ${state.creatorName}"),
            subtitle = BystiStrings.tr("Навигация по публикациям автора", "Browse author posts by tag"),
            modifier = Modifier.padding(bottom = 14.dp),
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BystiPillButton(
                        BystiStrings.tr("Обновить", "Refresh"),
                        onClick = { viewModel.refresh() },
                        accent = accent,
                        icon = BystiIcon.Refresh,
                        enabled = !state.isLoading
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

        when {
            state.isLoading -> BystiLoadingState(BystiStrings.tr("Загружаем теги автора…", "Loading author tags…"))
            state.error != null -> BystiMessageState(
                title = BystiStrings.tr("Не удалось загрузить теги", "Could not load tags"),
                message = state.error.orEmpty(),
                actionText = BystiStrings.tr("Повторить", "Retry"),
                onAction = { viewModel.retry() }
            )
            state.needsCreator -> BystiMessageState(
                title = BystiStrings.tr("Сначала выберите автора", "Choose an author first"),
                message = BystiStrings.tr("Откройте автора в разделе «Подписки», чтобы загрузить его теги.", "Open an author from Subscriptions to load their tags."),
                actionText = BystiStrings.tr("Открыть подписки", "Open subscriptions"),
                onAction = onOpenSubscriptions
            )
            else -> {
                state.warning?.let {
                    Text(
                        it,
                        color = BystiColors.Warning,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                    )
                }
                if (state.tags.isEmpty()) {
                    BystiMessageState(
                        title = BystiStrings.tr("Тегов пока нет", "No tags yet"),
                        message = BystiStrings.tr("У этого автора не найдены теги в публикациях.", "No tags were found in this author's posts."),
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = BystiDimens.CardWidth),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(state.tags, key = { _, tag -> tag.id }) { index, tag ->
                            BoostyGlassCard(
                                onClick = {
                                    val blog = state.blog ?: return@BoostyGlassCard
                                    onTagSelected(blog, state.creatorName ?: blog, tag)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height((64f * bystiCardSizeFactor()).dp)
                                    .then(if (index == 0) Modifier.focusRequester(firstTag) else Modifier),
                                accent = accent,
                                radius = 14.dp
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "# ${tag.title}",
                                        color = BystiColors.TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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
