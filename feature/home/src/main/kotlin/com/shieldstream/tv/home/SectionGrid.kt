package com.shieldstream.tv.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.shieldstream.tv.domain.CatalogRepository
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.CatalogRow
import com.shieldstream.tv.model.HomeFilter
import com.shieldstream.tv.model.RowStyle
import com.shieldstream.tv.model.Lang
import com.shieldstream.tv.ui.component.CardFacts
import com.shieldstream.tv.ui.component.GridCard
import com.shieldstream.tv.ui.component.LandscapeWidth
import com.shieldstream.tv.ui.component.TvButton
import com.shieldstream.tv.ui.component.requestFocusWithRetry
import com.shieldstream.tv.ui.theme.AppColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class SectionGridState(val items: List<CatalogItem> = emptyList(), val loading: Boolean = false, val ended: Boolean = false, val failed: Boolean = false)

@HiltViewModel
class SectionGridViewModel @Inject constructor(
    private val catalog: CatalogRepository,
    private val settings: SettingsRepository,
    private val profiles: com.shieldstream.tv.domain.ProfileRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(SectionGridState())
    internal val state = _state.asStateFlow()
    private var selected: Triple<HomeFilter, String, String>? = null
    private var nextPage = 1
    private var job: Job? = null
    private var pageableProfile: Pair<String, Boolean>? = null
    private val pageableIds = mutableMapOf<HomeFilter, Set<String>>()

    private fun idsFor(filter: HomeFilter): Set<String> {
        val profile = profiles.active.value.let { it.id to it.kids }
        if (profile != pageableProfile) {
            pageableIds.clear()
            pageableProfile = profile
        }
        return pageableIds.getOrPut(filter) { catalog.pageableRows(filter, SettingsRepository.DEFAULT_HOME_ROW_ITEM_LIMIT).keys.toSet() }
    }

    internal fun pageable(row: CatalogRow, filter: HomeFilter): Boolean = row.style == RowStyle.POSTER &&
        (row.id.startsWith("cat_") || row.id in idsFor(filter))
    internal fun canOpen(row: CatalogRow, filter: HomeFilter): Boolean = pageable(row, filter) ||
        (row.style == RowStyle.POSTER && row.fullItems != null) || row.style == RowStyle.MY_LIST
    internal fun start(row: CatalogRow, filter: HomeFilter) {
        val selection = Triple(filter, row.id, profiles.active.value.id)
        if (selected == selection) {
            if (_state.value.items.isEmpty() && !_state.value.failed && !_state.value.ended) more()
            return
        }
        close()
        selected = selection
        if (!pageable(row, filter)) {
            _state.value = SectionGridState(row.fullItems ?: row.items, ended = true)
        } else more()
    }
    fun more() {
        val selection = selected ?: return
        val (filter, id, profile) = selection
        val current = _state.value
        if (current.loading || current.ended) return
        _state.value = current.copy(loading = true, failed = false)
        job = viewModelScope.launch {
            try {
                val limit = settings.homeRowItemLimit.first()
                val known = current.items.mapTo(HashSet()) { it.key }
                var added = emptyList<CatalogItem>()
                var ended = false
                repeat(3) {
                    if (added.isNotEmpty() || ended) return@repeat
                    val page = catalog.loadMoreRow(filter, id, nextPage, limit)
                    if (page == null) ended = true
                    else {
                        nextPage++
                        added = page.filter { known.add(it.key) }
                    }
                }
                if (selected == selection && profiles.active.value.id == profile) {
                    _state.value = SectionGridState(current.items + added, ended = ended, failed = !ended && added.isEmpty())
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { _state.value = current.copy(loading = false, failed = true) }
        }
    }
    fun pause() {
        job?.cancel()
        if (_state.value.loading) _state.value = _state.value.copy(loading = false)
    }
    fun close() {
        pause()
        selected = null
        nextPage = 1
        _state.value = SectionGridState()
    }
    internal fun newFacts() = CardFacts { catalog.titleFacts(it) }
}

@Composable
internal fun SectionGrid(row: CatalogRow, filter: HomeFilter, viewModel: SectionGridViewModel, onOpen: (CatalogItem) -> Unit, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val grid = rememberLazyGridState()
    val facts = remember(row.id) { viewModel.newFacts() }
    var focusedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val requester = remember { FocusRequester() }
    val retry = remember { FocusRequester() }
    LaunchedEffect(row.id, filter) { viewModel.start(row, filter) }
    DisposableEffect(viewModel) { onDispose { viewModel.pause() } }
    LaunchedEffect(state.items.isNotEmpty(), state.failed) {
        if (state.items.isNotEmpty()) {
            val index = state.items.indexOfFirst { it.key == focusedKey }.coerceAtLeast(0)
            if (grid.layoutInfo.visibleItemsInfo.none { it.index == index }) grid.scrollToItem(index)
            requester.requestFocusWithRetry()
        } else if (state.failed) retry.requestFocusWithRetry()
    }
    val nearEnd by remember { derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) >= state.items.size - 8 } }
    LaunchedEffect(nearEnd, state.items.size, state.loading, state.failed) {
        if (nearEnd && state.items.isNotEmpty() && !state.failed && !state.loading) viewModel.more()
    }
    BackHandler { viewModel.close(); onClose() }
    Column(Modifier.fillMaxSize().background(AppColors.Canvas).padding(24.dp)) {
        Text(row.title, color = Color.White, fontSize = 26.sp, modifier = Modifier.padding(bottom = 12.dp))
        LazyVerticalGrid(columns = GridCells.Adaptive(LandscapeWidth), state = grid, modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.items, key = { it.key }) { item ->
                GridCard(item, facts, { onOpen(item) },
                    modifier = if (item.key == (focusedKey ?: state.items.firstOrNull()?.key)) Modifier.focusRequester(requester) else Modifier,
                    onFocused = { focusedKey = item.key })
            }
        }
        if (state.loading) Text(catalogText("Cargando…", "Loading…"), color = Color.White)
        if (state.ended && state.items.isEmpty()) Text(catalogText("Sin resultados", "No results"), color = Color.White)
        if (state.failed) TvButton(catalogText("Reintentar", "Retry"), viewModel::more, Modifier.focusRequester(retry))
    }
}

internal fun catalogText(es: String, en: String): String = if (Lang.isEnglish) en else es
