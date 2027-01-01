package com.shieldstream.tv.data.repository

import com.shieldstream.tv.data.security.TokenStore
import com.shieldstream.tv.domain.ProfileRepository
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.model.HomeFilter
import com.shieldstream.tv.model.Profile
import com.shieldstream.tv.network.api.TmdbApi
import com.shieldstream.tv.network.dto.TmdbMovieDto
import com.shieldstream.tv.network.dto.TmdbPaginated
import com.shieldstream.tv.strings.Texts
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CatalogHomeTraktTest {
    private val tmdb = mockk<TmdbApi>()
    private val trakt = mockk<TraktClient>()
    private val texts = mockk<Texts> {
        every { get(any(), *anyVararg()) } answers { "text-${firstArg<Int>()}" }
    }
    private val settings = mockk<SettingsRepository> {
        every { onlyReleasedEnabled } returns false
    }
    private val store = mockk<TokenStore>()
    private val activeProfile = MutableStateFlow(Profile(id = "test", name = "Test", avatar = 0))
    private val repository = CatalogRepositoryImpl(
        tmdb = tmdb,
        torrentio = mockk(),
        extras = mockk(),
        store = store,
        settings = settings,
        profiles = mockk<ProfileRepository> {
            every { active } returns activeProfile
        },
        texts = texts,
        trakt = trakt,
    )

    @Test
    fun `missing TMDB key prevents network catalog load`() = runTest {
        every { store.tmdbKey } returns null
        assertTrue(runCatching { repository.getHome(HomeFilter.MOVIES, 20) }.isFailure)
    }

    @Test
    fun `TMDB rows survive rejected Trakt app identity without a linked account`() = runTest {
        configureTmdb()
        coEvery { trakt.get(any(), null) } returns TraktResponse(401, null)
        val rows = repository.getHome(HomeFilter.MOVIES, 20)
        assertEquals("123", rows.first { it.id == "m_top10" }.items.single().id)
        assertTrue(rows.none { it.id.startsWith("m_watched") })
    }

    @Test
    fun `TMDB rows survive temporary Trakt outage`() = runTest {
        configureTmdb()
        coEvery { trakt.get(any(), null) } throws java.io.IOException("Unavailable")
        assertTrue(repository.getHome(HomeFilter.MOVIES, 20).any { it.id == "m_top10" })
    }

    @Test
    fun `complete service failure still exposes a catalog error`() = runTest {
        every { store.tmdbKey } returns "tmdb-fixture"
        val error = java.io.IOException("TMDB unavailable")
        coEvery { tmdb.trendingMovies(any(), any()) } throws error
        coEvery { tmdb.popularMovies(any(), any()) } throws error
        coEvery { tmdb.topRatedMovies(any(), any()) } throws error
        coEvery { tmdb.nowPlayingMovies(any(), any(), any()) } throws error
        coEvery { tmdb.discoverMovies(any(), any(), any(), any(), any()) } throws error
        coEvery { trakt.get(any(), null) } returns TraktResponse(503, null)
        assertEquals("TMDB unavailable", runCatching { repository.getHome(HomeFilter.MOVIES, 20) }.exceptionOrNull()?.message)
    }

    @Test
    fun `random discovery reaches a later page without list or progress`() = runTest {
        every { store.tmdbKey } returns "tmdb-fixture"
        coEvery { tmdb.discoverMovieQuery(any(), any()) } answers {
            val page = secondArg<Map<String, String>>().getValue("page").toInt()
            TmdbPaginated(page, listOf(TmdbMovieDto(id = page, title = "Fixture $page", poster_path = "/fixture.jpg")), 10)
        }
        val item = repository.randomCatalogItem(HomeFilter.MOVIES, emptySet(), kotlin.random.Random(3))
        assertTrue(item!!.id.toInt() > 1)
        val second = repository.randomCatalogItem(HomeFilter.MOVIES, setOf(item.key), kotlin.random.Random(3))
        assertTrue(second!!.key != item.key)
    }

    @Test
    fun `random discovery falls back to the first accessible page`() = runTest {
        every { store.tmdbKey } returns "tmdb-fixture"
        coEvery { tmdb.discoverMovieQuery(any(), any()) } answers {
            if (secondArg<Map<String, String>>()["page"] != "1") throw java.io.IOException("fixture")
            TmdbPaginated(1, listOf(TmdbMovieDto(id = 1, title = "Fixture", poster_path = "/fixture.jpg")), 3)
        }
        assertEquals("1", repository.randomCatalogItem(HomeFilter.MOVIES, emptySet(), kotlin.random.Random(5))?.id)
    }

    @Test
    fun `series discovery queries only television and respects profile restrictions`() = runTest {
        every { store.tmdbKey } returns "tmdb-fixture"
        activeProfile.value = activeProfile.value.copy(kids = true)
        coEvery { tmdb.discoverTvQuery(any(), any()) } answers {
            val query = secondArg<Map<String, String>>()
            assertEquals("10762", query["with_genres"])
            assertEquals("false", query["include_adult"])
            TmdbPaginated(results = listOf(com.shieldstream.tv.network.dto.TmdbTvDto(id = 9, name = "Fixture", poster_path = "/fixture.jpg")))
        }
        assertEquals(com.shieldstream.tv.model.MediaType.TV, repository.randomCatalogItem(HomeFilter.TV, emptySet())?.type)
        io.mockk.coVerify(exactly = 0) { tmdb.discoverMovieQuery(any(), any()) }
    }

    @Test
    fun `mixed discovery tolerates unavailable movie catalog and returns a show`() = runTest {
        every { store.tmdbKey } returns "tmdb-fixture"
        coEvery { tmdb.discoverMovieQuery(any(), any()) } throws java.io.IOException("fixture")
        coEvery { tmdb.discoverTvQuery(any(), any()) } returns TmdbPaginated(results = listOf(com.shieldstream.tv.network.dto.TmdbTvDto(id = 9, name = "Fixture", poster_path = "/fixture.jpg")))
        assertEquals(com.shieldstream.tv.model.MediaType.TV, repository.randomCatalogItem(HomeFilter.ALL, emptySet(), kotlin.random.Random(1))?.type)
    }

    @Test
    fun `empty discovery and missing configuration are distinct states`() = runTest {
        every { store.tmdbKey } returns "tmdb-fixture"
        coEvery { tmdb.discoverMovieQuery(any(), any()) } returns TmdbPaginated()
        assertEquals(null, repository.randomCatalogItem(HomeFilter.MOVIES, emptySet()))
        every { store.tmdbKey } returns null
        assertTrue(runCatching { repository.randomCatalogItem(HomeFilter.MOVIES, emptySet()) }.isFailure)
    }

    @Test
    fun `discovery cancellation is propagated to the request`() = runTest {
        every { store.tmdbKey } returns "tmdb-fixture"
        coEvery { tmdb.discoverMovieQuery(any(), any()) } coAnswers { kotlinx.coroutines.awaitCancellation() }
        val job = kotlinx.coroutines.CoroutineScope(coroutineContext).launch { repository.randomCatalogItem(HomeFilter.MOVIES, emptySet()) }
        runCurrent()
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
    }

    private fun configureTmdb() {
        every { store.tmdbKey } returns "tmdb-fixture"
        coEvery { tmdb.trendingMovies("tmdb-fixture", 1) } returns TmdbPaginated(
            results = listOf(TmdbMovieDto(id = 123, title = "Fixture", poster_path = "/fixture.jpg")),
        )
        coEvery { tmdb.popularMovies(any(), any()) } returns TmdbPaginated()
        coEvery { tmdb.topRatedMovies(any(), any()) } returns TmdbPaginated()
        coEvery { tmdb.nowPlayingMovies(any(), any(), any()) } returns TmdbPaginated()
        coEvery { tmdb.discoverMovies(any(), any(), any(), any(), any()) } returns TmdbPaginated()
    }
}
