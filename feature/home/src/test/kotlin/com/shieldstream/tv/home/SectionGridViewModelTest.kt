package com.shieldstream.tv.home

import com.shieldstream.tv.domain.CatalogRepository
import com.shieldstream.tv.domain.ProfileRepository
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.CatalogRow
import com.shieldstream.tv.model.HomeFilter
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.model.Profile
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SectionGridViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val catalog = mockk<CatalogRepository>()
    private val settings = mockk<SettingsRepository> { every { homeRowItemLimit } returns flowOf(30) }
    private val profiles = mockk<ProfileRepository> { every { active } returns MutableStateFlow(Profile("fixture", "Test", 0)) }
    private val vm = SectionGridViewModel(catalog, settings, profiles)
    private fun item(id: String) = CatalogItem(id, null, MediaType.MOVIE, id, "", null, null, null, null)
    private val row = CatalogRow("cat_SCIFI_0", "Science fiction", listOf(item("a")))

    @Test fun `pages retain exact row and deduplicate without reloading on return`() = runTest {
        coEvery { catalog.loadMoreRow(HomeFilter.MOVIES, row.id, 1, 30) } returns listOf(item("a"), item("b"))
        coEvery { catalog.loadMoreRow(HomeFilter.MOVIES, row.id, 2, 30) } returns listOf(item("b"), item("c"))
        coEvery { catalog.loadMoreRow(HomeFilter.MOVIES, row.id, 3, 30) } returns null
        vm.start(row, HomeFilter.MOVIES)
        assertEquals(listOf("a", "b"), vm.state.value.items.map { it.id })
        vm.more()
        assertEquals(listOf("a", "b", "c"), vm.state.value.items.map { it.id })
        vm.start(row, HomeFilter.MOVIES)
        coVerify(exactly = 1) { catalog.loadMoreRow(HomeFilter.MOVIES, row.id, 1, 30) }
        vm.more()
        assertTrue(vm.state.value.ended)
        vm.close()
        assertTrue(vm.state.value.items.isEmpty())
    }

    @Test fun `failed additional page can be retried without losing current titles`() = runTest {
        coEvery { catalog.loadMoreRow(HomeFilter.MOVIES, row.id, 1, 30) } returns listOf(item("a"))
        coEvery { catalog.loadMoreRow(HomeFilter.MOVIES, row.id, 2, 30) } throws java.io.IOException("fixture")
        vm.start(row, HomeFilter.MOVIES)
        vm.more()
        assertTrue(vm.state.value.failed)
        assertEquals(listOf("a"), vm.state.value.items.map { it.id })
        coEvery { catalog.loadMoreRow(HomeFilter.MOVIES, row.id, 2, 30) } returns listOf(item("b"))
        vm.more()
        assertEquals(listOf("a", "b"), vm.state.value.items.map { it.id })
    }
    @Test fun `closing a grid cancels its pending request and clears data`() = runTest {
        coEvery { catalog.loadMoreRow(HomeFilter.MOVIES, row.id, 1, 30) } coAnswers { kotlinx.coroutines.awaitCancellation() }
        vm.start(row, HomeFilter.MOVIES)
        assertTrue(vm.state.value.loading)
        vm.close()
        assertFalse(vm.state.value.loading)
        assertTrue(vm.state.value.items.isEmpty())
    }
    @Test fun `repeated eligibility checks build the pageable catalog only once per filter`() {
        every { catalog.pageableRows(HomeFilter.MOVIES, any()) } returns mapOf("popular" to 2)
        val popular = CatalogRow("popular", "Popular", listOf(item("a")))
        repeat(1000) { assertTrue(vm.canOpen(popular, HomeFilter.MOVIES)) }
        io.mockk.verify(exactly = 1) { catalog.pageableRows(HomeFilter.MOVIES, any()) }
        coVerify(exactly = 0) { catalog.loadMoreRow(any(), any(), any(), any()) }
    }
}
