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
import androidx.compose.ui.platform.testTag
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
import com.shieldstream.tv.settings.LocalRowSlot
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
    UpdateDialog(visible.state, viewModel::later, viewModel::update, viewModel::confirmInstall, viewModel::cancel, viewModel::checkNow,
        { permissionUnavailable = !viewModel.openInstallPermission(context) }, permissionUnavailable)
}

@Composable
internal fun UpdateDialog(
    state: UpdateState,
    onLater: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onPermission: () -> Unit,
    permissionUnavailable: Boolean = false,
) {
    Dialog(onDismissRequest = onLater, properties = DialogProperties(usePlatformDefaultWidth = false)) {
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
                is UpdateState.ReadyToInstall -> state.update
                is UpdateState.Installing -> state.update
                is UpdateState.Failed -> state.update
                is UpdateState.Cancelled -> state.update
                else -> null
            }
            val scroll = rememberScrollState()
            val headerFocus = remember { FocusRequester() }
            LaunchedEffect(state is UpdateState.Available) {
                if (state is UpdateState.Available) {
                    scroll.scrollTo(0)
                    headerFocus.requestFocusWithRetry()
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stateTitle(state), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    modifier = if (state is UpdateState.Available) Modifier.fillMaxWidth().focusRequester(headerFocus).testTag("update-header").readable() else Modifier)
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
                    is UpdateState.ReadyToInstall -> Text(localizedStringResource(StringsR.string.update_before_install), color = Color.White)
                    is UpdateState.Installing -> Text(localizedStringResource(StringsR.string.settings_press_install_in_android_s_window), color = Color.White)
                    else -> Unit
                }
            }
            Spacer(Modifier.height(16.dp))
            when (state) {
                is UpdateState.Available -> Buttons(localizedStringResource(StringsR.string.update_download_install), onDownload, localizedStringResource(StringsR.string.settings_not_now), onLater, initialFocus = false)
                is UpdateState.ReadyToInstall -> Buttons(localizedStringResource(StringsR.string.update_confirm_install), onInstall, localizedStringResource(StringsR.string.settings_cancel), onCancel)
                UpdateState.Checking, is UpdateState.Downloading -> Buttons(localizedStringResource(StringsR.string.settings_cancel), onCancel)
                is UpdateState.NeedsPermission -> Buttons(localizedStringResource(StringsR.string.settings_open_settings), onPermission, localizedStringResource(StringsR.string.settings_cancel), onCancel)
                is UpdateState.Failed, is UpdateState.Cancelled -> Buttons(localizedStringResource(StringsR.string.settings_retry), onRetry, localizedStringResource(StringsR.string.settings_close), onLater)
                else -> Buttons(localizedStringResource(StringsR.string.settings_close), onLater)
            }
        }
    }
}

@Composable
private fun Notes(update: AppUpdate) {
    if (update.notes.isNotBlank()) {
        Text(localizedStringResource(StringsR.string.settings_what_s_new), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        remember(update.notes) { noteBlocks(update.notes) }.forEach { block ->
            Text(block, color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, modifier = Modifier.fillMaxWidth().readable())
        }
    }
}

internal fun noteBlocks(notes: String): List<String> = buildList {
    for (line in notes.lines()) {
        var start = 0
        while (line.length - start > 200) {
            val space = line.lastIndexOf(' ', start + 200).takeIf { it > start } ?: (start + 200)
            add(line.substring(start, space))
            start = space
            if (line.getOrNull(start) == ' ') start++
        }
        add(line.substring(start))
    }
}

@Composable
private fun Modifier.readable(): Modifier {
    var focused by remember { mutableStateOf(false) }
    return border(1.dp, if (focused) AppColors.FocusOutline else Color.Transparent, AppShapes.Small)
        .onFocusChanged { focused = it.isFocused }.focusable().padding(4.dp)
}

@Composable
private fun Buttons(primary: String, onPrimary: () -> Unit, secondary: String? = null, onSecondary: () -> Unit = {}, initialFocus: Boolean = true) {
    val requester = remember { FocusRequester() }
    LaunchedEffect(primary, initialFocus) { if (initialFocus) requester.requestFocusWithRetry() }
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
    is UpdateState.ReadyToInstall -> localizedStringResource(StringsR.string.settings_ready_to_install)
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
    val prompt by viewModel.prompt.collectAsStateWithLifecycle()
    val rowRequester = LocalRowSlot.current?.requester
    var wasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(prompt) {
        if (prompt is UpdatePromptUiState.Visible) wasVisible = true
        else if (wasVisible) {
            wasVisible = false
            rowRequester?.requestFocusWithRetry()
        }
    }
    OpenSetting(
        title = localizedStringResource(StringsR.string.settings_check_for_updates),
        help = if (state == UpdateState.Idle) localizedStringResource(StringsR.string.update_manual_help) else stateTitle(state),
        value = (state as? UpdateState.Downloading)?.let { "${(it.progress * 100).toInt()} %" },
        chevron = true,
        onClick = viewModel::checkNow,
    )
}
