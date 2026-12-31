package com.shieldstream.tv.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.shieldstream.tv.media.diagnostics.PlaybackReport
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.localizedStringResource
import com.shieldstream.tv.ui.component.SidePanel
import com.shieldstream.tv.ui.component.TvButton
import com.shieldstream.tv.ui.component.requestFocusWithRetry
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class PlaybackDiagnosticViewModel @Inject constructor(
    private val report: PlaybackReport,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val status = report.status
    val message = MutableStateFlow<Int?>(null)

    fun enable(value: Boolean) {
        viewModelScope.launch {
            if (!runCatching { report.setEnabled(value) }.getOrDefault(false)) message.value = StringsR.string.diagnostic_failed
        }
    }

    fun clear() {
        viewModelScope.launch {
            message.value = if (runCatching { report.clear() }.getOrDefault(false)) StringsR.string.diagnostic_cleared else StringsR.string.diagnostic_failed
        }
    }

    fun export(uri: Uri) {
        viewModelScope.launch {
            val success = runCatching {
                val reportText = report.export().text
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri)).use { it.write(reportText.toByteArray(Charsets.UTF_8)) }
                }
            }.isSuccess
            message.value = if (success) StringsR.string.diagnostic_saved else StringsR.string.diagnostic_failed
        }
    }

    fun filename() = "kasicine-diagnostico-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())}.txt"
}

@Composable
internal fun DiagnosticToggleSetting(viewModel: PlaybackDiagnosticViewModel = hiltViewModel()) {
    val state by viewModel.status.collectAsStateWithLifecycle()
    SwitchSetting(
        title = localizedStringResource(StringsR.string.diagnostic_detailed),
        help = localizedStringResource(StringsR.string.diagnostic_detailed_help),
        checked = state.enabled,
        onChange = viewModel::enable,
    )
}

@Composable
internal fun DiagnosticExportSetting(viewModel: PlaybackDiagnosticViewModel = hiltViewModel()) {
    val state by viewModel.status.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) viewModel.export(uri)
    }
    OpenSetting(
        title = localizedStringResource(StringsR.string.diagnostic_export),
        help = message?.let { localizedStringResource(it) }
            ?: localizedStringResource(StringsR.string.diagnostic_export_help, state.events, state.errors),
        value = localizedStringResource(if (state.events > 0) StringsR.string.diagnostic_available else StringsR.string.diagnostic_empty),
        onClick = {
            if (runCatching { launcher.launch(viewModel.filename()) }.isFailure) viewModel.message.value = StringsR.string.diagnostic_picker_unavailable
        },
        chevron = false,
    )
}

@Composable
internal fun DiagnosticClearSetting(viewModel: PlaybackDiagnosticViewModel = hiltViewModel()) {
    var confirming by remember { mutableStateOf(false) }
    val cancel = remember { FocusRequester() }
    OpenSetting(
        title = localizedStringResource(StringsR.string.diagnostic_clear),
        help = localizedStringResource(StringsR.string.diagnostic_clear_help),
        onClick = { confirming = true },
        chevron = false,
    )
    if (confirming) {
        SidePanel(title = localizedStringResource(StringsR.string.diagnostic_clear), onClose = { confirming = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(localizedStringResource(StringsR.string.diagnostic_clear_help))
                TvButton(localizedStringResource(StringsR.string.settings_cancel), { confirming = false }, Modifier.focusRequester(cancel))
                TvButton(localizedStringResource(StringsR.string.diagnostic_clear), { confirming = false; viewModel.clear() })
            }
        }
        LaunchedEffect(Unit) { cancel.requestFocusWithRetry() }
    }
}
