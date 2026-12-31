package com.shieldstream.tv.settings.update

import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldstream.tv.domain.AppUpdate
import com.shieldstream.tv.domain.UpdateProblem
import com.shieldstream.tv.domain.UpdateState
import com.shieldstream.tv.settings.OpenSetting
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import com.shieldstream.tv.ui.component.TvButton
import com.shieldstream.tv.ui.component.requestFocusWithRetry
import com.shieldstream.tv.ui.theme.AppColors
import com.shieldstream.tv.ui.theme.AppShapes
import java.text.NumberFormat

@Composable
fun UpdatePrompt(viewModel: UpdateViewModel = hiltViewModel()) {
    val prompt by viewModel.prompt.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.onResumed()
        onPauseOrDispose { }
    }
    val visible = prompt as? UpdatePromptUiState.Visible ?: return
    val context = LocalContext.current
    var permissionUnavailable by remember { mutableStateOf(false) }
    val state = visible.state
    Dialog(onDismissRequest = viewModel::later, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxHeight(0.9f)
            .background(AppColors.Dialog, AppShapes.Card).border(1.dp, AppColors.Outline, AppShapes.Card).padding(28.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Image(painterResource(com.shieldstream.tv.ui.R.drawable.bambi_logo), "KasiCine", Modifier.size(64.dp))
                Column {
                    Text("KasiCine", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text(localizedStringResource(StringsR.string.settings_updates), color = AppColors.AccentText, fontSize = 20.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            val update = when (state) {
                is UpdateState.Available -> state.update
                is UpdateState.Downloading -> state.update
                is UpdateState.NeedsPermission -> state.update
                is UpdateState.Installing -> state.update
                is UpdateState.Failed -> state.update
                is UpdateState.Cancelled -> state.update
                else -> null
            }
            var notesFocused by remember { mutableStateOf(false) }
            val scroll = rememberScrollState()
            val detailModifier = Modifier.weight(1f).fillMaxWidth()
            val contentModifier = if (state is UpdateState.Available && state.update.notes.isNotBlank()) {
                detailModifier.border(1.dp, if (notesFocused) AppColors.Accent else Color.Transparent, AppShapes.Card)
                    .onFocusChanged { notesFocused = it.isFocused }.focusable().verticalScroll(scroll).padding(8.dp)
            } else detailModifier.verticalScroll(scroll)
            Column(contentModifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stateTitle(state), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                if (state is UpdateState.Available) {
                    Text(localizedStringResource(StringsR.string.update_current_version, state.current), color = Color.White)
                }
                if (update != null) {
                    Text(localizedStringResource(StringsR.string.update_info, update.version, update.versionCode.toString(), formatBytes(update.sizeBytes)), color = AppColors.AccentText)
                }
                when (state) {
                    is UpdateState.Available -> Notes(state.update)
                    is UpdateState.Downloading -> {
                        Text("${(state.progress * 100).toInt()} % · ${formatBytes(state.bytes)} / ${formatBytes(state.update.sizeBytes)}", color = Color.White)
                        ProgressBar(state.progress)
                    }
                    is UpdateState.NeedsPermission -> {
                        Text(localizedStringResource(StringsR.string.settings_android_asks_to_allow_bambi_to_install), color = Color.White)
                        if (permissionUnavailable) Text(localizedStringResource(StringsR.string.update_permission_unavailable), color = AppColors.AccentText)
                    }
                    is UpdateState.Installing -> Text(localizedStringResource(StringsR.string.settings_press_install_in_android_s_window), color = Color.White)
                    else -> Unit
                }
            }
            Spacer(Modifier.height(16.dp))
            when (state) {
                is UpdateState.Available -> Buttons(localizedStringResource(StringsR.string.update_download_install), viewModel::update, localizedStringResource(StringsR.string.settings_not_now), viewModel::later)
                UpdateState.Checking, is UpdateState.Downloading -> Buttons(localizedStringResource(StringsR.string.settings_cancel), viewModel::cancel)
                is UpdateState.NeedsPermission -> Buttons(localizedStringResource(StringsR.string.settings_open_settings), { permissionUnavailable = !viewModel.openInstallPermission(context) }, localizedStringResource(StringsR.string.settings_cancel), viewModel::cancel)
                is UpdateState.Failed, is UpdateState.Cancelled -> Buttons(localizedStringResource(StringsR.string.settings_retry), viewModel::checkNow, localizedStringResource(StringsR.string.settings_close), viewModel::later)
                else -> Buttons(localizedStringResource(StringsR.string.settings_close), viewModel::later)
            }
        }
    }
}

@Composable
private fun Notes(update: AppUpdate) {
    if (update.notes.isNotBlank()) {
        Text(localizedStringResource(StringsR.string.settings_what_s_new), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(update.notes, color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp)
    }
}

@Composable
private fun Buttons(primary: String, onPrimary: () -> Unit, secondary: String? = null, onSecondary: () -> Unit = {}) {
    val requester = remember { FocusRequester() }
    LaunchedEffect(primary) { requester.requestFocusWithRetry() }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        TvButton(text = primary, onClick = onPrimary, modifier = Modifier.focusRequester(requester))
        if (secondary != null) TvButton(text = secondary, onClick = onSecondary)
    }
}

@Composable
private fun ProgressBar(progress: Float) {
    Box(Modifier.fillMaxWidth().height(8.dp).background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(4.dp))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(8.dp).background(AppColors.Accent, RoundedCornerShape(4.dp)))
    }
}

private fun formatBytes(bytes: Long): String = if (bytes < 1024 * 1024) "$bytes B" else
    "${NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }.format(bytes / 1048576.0)} MiB"

@Composable
private fun stateTitle(state: UpdateState): String = when (state) {
    UpdateState.Unsupported -> localizedStringResource(StringsR.string.settings_the_testing_app_doesn_t_self_update)
    UpdateState.Idle -> localizedStringResource(StringsR.string.settings_check_for_updates)
    UpdateState.Checking -> localizedStringResource(StringsR.string.settings_checking_for_updates)
    is UpdateState.UpToDate -> localizedStringResource(StringsR.string.update_latest_version, state.current)
    is UpdateState.Available -> localizedStringResource(StringsR.string.update_available_version, state.update.version)
    is UpdateState.Downloading -> localizedStringResource(StringsR.string.update_downloading_version, state.update.version)
    is UpdateState.Cancelled -> localizedStringResource(StringsR.string.update_cancelled)
    is UpdateState.NeedsPermission -> localizedStringResource(StringsR.string.settings_install_permission_needed)
    is UpdateState.Installing -> localizedStringResource(StringsR.string.settings_ready_to_install)
    is UpdateState.Failed -> localizedStringResource(problemResource(state.problem))
}

private fun problemResource(problem: UpdateProblem): Int = when (problem) {
    UpdateProblem.REPOSITORY_UNAVAILABLE -> StringsR.string.update_repository_unavailable
    UpdateProblem.NO_RELEASE -> StringsR.string.update_no_release
    UpdateProblem.NO_APK -> StringsR.string.update_no_apk
    UpdateProblem.INVALID_METADATA -> StringsR.string.update_invalid_metadata
    UpdateProblem.NETWORK -> StringsR.string.update_network
    UpdateProblem.RATE_LIMIT -> StringsR.string.update_rate_limit
    UpdateProblem.INSUFFICIENT_SPACE -> StringsR.string.update_space
    UpdateProblem.INCOMPLETE_DOWNLOAD -> StringsR.string.update_incomplete
    UpdateProblem.INTEGRITY -> StringsR.string.update_integrity
    UpdateProblem.PACKAGE -> StringsR.string.update_package
    UpdateProblem.VERSION -> StringsR.string.update_version
    UpdateProblem.SIGNATURE -> StringsR.string.update_signature
    UpdateProblem.ANDROID_VERSION -> StringsR.string.update_android_version
    UpdateProblem.ABI -> StringsR.string.update_abi
    UpdateProblem.UNSAFE_REDIRECT -> StringsR.string.update_unsafe_redirect
    UpdateProblem.INSTALL_FAILED -> StringsR.string.update_install_failed
    UpdateProblem.INSTALL_CANCELLED -> StringsR.string.update_install_cancelled
}

@Composable
internal fun UpdateSetting(viewModel: UpdateViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    OpenSetting(
        title = localizedStringResource(StringsR.string.settings_check_for_updates),
        help = if (state == UpdateState.Idle) localizedStringResource(StringsR.string.update_manual_help) else stateTitle(state),
        value = (state as? UpdateState.Downloading)?.let { "${(it.progress * 100).toInt()} %" },
        chevron = true,
        onClick = viewModel::checkNow,
    )
}
