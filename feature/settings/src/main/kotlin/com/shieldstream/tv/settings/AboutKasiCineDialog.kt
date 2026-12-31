package com.shieldstream.tv.settings

import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shieldstream.tv.domain.UpdateDistribution
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import com.shieldstream.tv.ui.component.TvButton
import com.shieldstream.tv.ui.component.requestFocusWithRetry
import com.shieldstream.tv.ui.theme.AppColors
import com.shieldstream.tv.ui.theme.AppShapes

@Composable
internal fun AboutKasiCineDialog(version: String, code: String, onClose: () -> Unit) {
    val context = LocalContext.current
    var browserUnavailable by remember { mutableStateOf(false) }
    fun open(url: String) {
        browserUnavailable = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }.isFailure
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val topFocus = remember { FocusRequester() }
        val scroll = rememberScrollState()
        // El primer objetivo pertenece al inicio del contenido, dentro de la ventana del diálogo.
        LaunchedEffect(Unit) {
            scroll.scrollTo(0)
            topFocus.requestFocusWithRetry()
        }
        Column(
            Modifier.widthIn(max = 760.dp).fillMaxWidth(0.94f).fillMaxHeight(0.9f)
                .background(AppColors.Dialog, AppShapes.Dialog)
                .border(1.dp, AppColors.Outline, AppShapes.Dialog)
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().focusRequester(topFocus).testTag("about-header").aboutReadable(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Image(painterResource(com.shieldstream.tv.ui.R.drawable.bambi_logo), "KasiCine", Modifier.size(72.dp))
                Column(Modifier.weight(1f)) {
                    Text("KasiCine", color = Color.White, fontSize = 30.sp)
                    Text(localizedStringResource(StringsR.string.about_version_code, version, code), color = AppColors.AccentText)
                }
            }
            AboutParagraph(localizedStringResource(StringsR.string.about_description))
            AboutParagraph(localizedStringResource(StringsR.string.about_based), color = AppColors.SecondaryText)
            AboutParagraph(UpdateDistribution.REPOSITORY_URL)
            TvButton(localizedStringResource(StringsR.string.about_open_repo), { open(UpdateDistribution.REPOSITORY_URL) })
            AboutParagraph(localizedStringResource(StringsR.string.about_upstream))
            AboutParagraph("https://github.com/grodri99/bambi")
            TvButton(localizedStringResource(StringsR.string.about_open_upstream), { open("https://github.com/grodri99/bambi") })
            if (browserUnavailable) AboutParagraph(localizedStringResource(StringsR.string.about_no_browser), AppColors.AccentText)
            AboutParagraph(localizedStringResource(StringsR.string.about_author), AppColors.AccentText)
            val credits = localizedStringResource(StringsR.string.about_credits)
            // La atribución conserva cada frase y cada bloque es alcanzable por D-pad.
            remember(credits) { credits.split(Regex("(?<=\\.)\\s+")) }.forEach { paragraph ->
                AboutParagraph(paragraph, color = AppColors.SecondaryText, small = true)
            }
            AboutParagraph(localizedStringResource(StringsR.string.about_license))
            TvButton(localizedStringResource(StringsR.string.settings_close), onClose)
        }
    }
}

@Composable
private fun AboutParagraph(text: String, color: Color = Color.White, small: Boolean = false) {
    Text(text, color = color, fontSize = if (small) 15.sp else 16.sp, modifier = Modifier.fillMaxWidth().aboutReadable())
}

/** El foco permite leer y desplazar también los párrafos sin acción clicable. */
@Composable
private fun Modifier.aboutReadable(): Modifier {
    var focused by remember { mutableStateOf(false) }
    return border(1.dp, if (focused) AppColors.FocusOutline else Color.Transparent, AppShapes.Small)
        .onFocusChanged { focused = it.isFocused }
        .focusable()
        .padding(4.dp)
}
