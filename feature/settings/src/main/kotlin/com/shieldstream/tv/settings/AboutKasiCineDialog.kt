package com.shieldstream.tv.settings

import android.content.Intent
import com.shieldstream.tv.domain.UpdateDistribution
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import com.shieldstream.tv.ui.component.TvButton
import com.shieldstream.tv.ui.component.requestFocusWithRetry
import com.shieldstream.tv.ui.theme.AppColors

@Composable
internal fun AboutKasiCineDialog(version: String, code: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val initialFocus = remember { FocusRequester() }
    var browserUnavailable by remember { mutableStateOf(false) }
    fun open(url: String) {
        browserUnavailable = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.isFailure
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = 760.dp).fillMaxHeight(0.9f)
                .background(AppColors.Dialog).padding(28.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Image(painterResource(com.shieldstream.tv.ui.R.drawable.bambi_logo), "KasiCine", Modifier.size(72.dp))
                Column {
                    Text("KasiCine", color = Color.White, fontSize = 30.sp)
                    Text(localizedStringResource(StringsR.string.about_version_code, version, code), color = AppColors.Accent)
                    Text(localizedStringResource(StringsR.string.about_license), color = Color.White)
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(localizedStringResource(StringsR.string.about_description), color = Color.White)
                Text(localizedStringResource(StringsR.string.about_based), color = Color.White)
                Text(localizedStringResource(StringsR.string.about_author), color = AppColors.Accent)
                Text(localizedStringResource(StringsR.string.about_upstream), color = Color.White)
                Text(UpdateDistribution.REPOSITORY_URL, color = Color.White)
                TvButton(localizedStringResource(StringsR.string.about_open_repo), { open(UpdateDistribution.REPOSITORY_URL) })
                Text("https://github.com/grodri99/bambi", color = Color.White)
                TvButton(localizedStringResource(StringsR.string.about_open_upstream), { open("https://github.com/grodri99/bambi") })
                if (browserUnavailable) Text(localizedStringResource(StringsR.string.about_no_browser), color = AppColors.Accent)
                Text(localizedStringResource(StringsR.string.about_credits), color = Color.White, fontSize = 15.sp)
            }
            Spacer(Modifier.height(12.dp))
            TvButton(localizedStringResource(StringsR.string.settings_cancel), onClose, Modifier.focusRequester(initialFocus))
        }
    }
    LaunchedEffect(Unit) { initialFocus.requestFocusWithRetry() }
}
