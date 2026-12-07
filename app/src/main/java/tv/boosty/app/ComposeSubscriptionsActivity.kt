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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

class ComposeSubscriptionsActivity : ComponentActivity() {
    private val viewModelFactory by lazy(LazyThreadSafetyMode.NONE) {
        SubscriptionsViewModelFactory(
            DefaultCatalogRepository(BoostyApiClient(applicationContext))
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
            val subscriptionsViewModel: SubscriptionsViewModel = viewModel(factory = viewModelFactory)
            BystiTheme {
                BystiAppFrame(section = BystiSection.Subscriptions) {
                    SubscriptionsScreen(
                        viewModel = subscriptionsViewModel,
                        accent = BystiColors.Accent,
                        onBack = { finish() },
                        onSearchAuthors = { startActivity(Intent(this@ComposeSubscriptionsActivity, CreatorSearchActivity::class.java)) },
                        onCreatorSelected = { creator ->
                            getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit()
                                .putString("last_creator_blog", creator.blogUrl)
                                .putString("last_creator_name", creator.name)
                                .apply()
                            startActivity(
                                Intent(this@ComposeSubscriptionsActivity, CreatorFeedActivity::class.java)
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
private fun SubscriptionsScreen(
    viewModel: SubscriptionsViewModel,
    accent: Color,
    onBack: () -> Unit,
    onSearchAuthors: () -> Unit,
    onCreatorSelected: (BoostyApiClient.Creator) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val firstCard = remember { FocusRequester() }

    LaunchedEffect(state.creators) {
        if (state.creators.isNotEmpty()) runCatching { firstCard.requestFocus() }
    }
    BackHandler(onBack = onBack)

    Column(
        Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 22.dp)
    ) {
        BystiPageHeader(
            title = BystiStrings.tr("Подписки", "Subscriptions"),
            subtitle = BystiStrings.tr("Авторы, на которых вы подписаны", "Authors you are subscribed to"),
            modifier = Modifier.padding(bottom = 14.dp),
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BystiPillButton(
                        BystiStrings.tr("Поиск", "Search"),
                        onClick = onSearchAuthors,
                        accent = accent,
                        icon = BystiIcon.Search
                    )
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
            state.isLoading -> BystiLoadingState(BystiStrings.tr("Загружаем подписки…", "Loading subscriptions…"))
            state.error != null -> BystiMessageState(
                title = BystiStrings.tr("Не удалось загрузить подписки", "Could not load subscriptions"),
                message = state.error.orEmpty(),
                actionText = BystiStrings.tr("Повторить", "Retry"),
                onAction = { viewModel.refresh() }
            )
            state.creators.isEmpty() -> BystiMessageState(
                title = BystiStrings.tr("Подписок не найдено", "No subscriptions found"),
                message = BystiStrings.tr("Найдите автора через поиск и подпишитесь на него в Boosty.", "Find an author via search and subscribe on Boosty.")
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = BystiDimens.CardWidth),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(state.creators, key = { _, creator -> creator.blogUrl }) { index, creator ->
                    BoostyGlassCard(
                        modifier = Modifier
                            .height((176f * bystiCardSizeFactor()).dp)
                            .then(if (index == 0) Modifier.focusRequester(firstCard) else Modifier),
                        accent = accent,
                        onClick = { onCreatorSelected(creator) }
                    ) {
                        Column(
                            Modifier.fillMaxSize().padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CatalogImage(
                                creator.avatar,
                                Modifier.size((84f * bystiCardSizeFactor()).dp).clip(CircleShape),
                                maxWidth = 256,
                                maxHeight = 256
                            )
                            Text(
                                creator.name,
                                color = BystiColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
