package tv.boosty.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

data class SettingsChoiceDialogState(
    val title: String,
    val options: List<String>,
    val selectedIndex: Int = -1,
    val dismissLabel: String = "Закрыть",
    val optionColors: List<Color> = emptyList(),
    val onSelected: (Int) -> Unit,
    val onBack: (() -> Unit)? = null
)

/**
 * D-pad friendly Compose replacement for the legacy Android choice dialogs.
 * The dialog only presents choices; persistence is delegated to SettingsViewModel.
 */
@Composable
fun SettingsChoiceDialog(
    state: SettingsChoiceDialogState?,
    accent: Color,
    onDismiss: () -> Unit
) {
    if (state == null) return
    val handleBack = state.onBack ?: onDismiss
    val firstOptionFocus = remember(state.title) { FocusRequester() }

    Dialog(
        onDismissRequest = handleBack,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .width(620.dp)
                .heightIn(max = 660.dp)
                .background(BystiColors.SurfaceElevated.copy(alpha = 0.99f), RoundedCornerShape(20.dp))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            androidx.compose.material3.Text(
                text = state.title,
                color = BystiColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
            )
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.options.forEachIndexed { index, label ->
                    val optionAccent = state.optionColors.getOrNull(index) ?: accent
                    val optionTextColor = when {
                        state.optionColors.getOrNull(index) != null && optionAccent.luminance() > 0.55f -> Color(0xFF202020)
                        else -> BystiColors.TextPrimary
                    }
                    BoostyGlassButton(
                        text = if (index == state.selectedIndex) "✓  $label" else label,
                        onClick = { onDismiss(); state.onSelected(index) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .then(if (index == 0) Modifier.focusRequester(firstOptionFocus) else Modifier),
                        accent = optionAccent,
                        textColor = optionTextColor,
                        surfaceAlpha = 0.18f,
                        radius = 12.dp,
                        contentAlignment = Alignment.CenterStart
                    )
                }
            }
            BoostyGlassButton(
                text = state.dismissLabel,
                onClick = handleBack,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                accent = accent,
                textColor = BystiColors.TextPrimary,
                surfaceAlpha = 0.14f,
                radius = 12.dp,
                contentAlignment = Alignment.CenterStart
            )
        }
    }

    LaunchedEffect(state.title, state.options.size) {
        if (state.options.isNotEmpty()) firstOptionFocus.requestFocus()
    }
}
