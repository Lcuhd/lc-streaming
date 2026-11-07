package com.lcplayer.windows.network

import com.lcplayer.windows.model.SeriesCategoriesResult
import com.lcplayer.windows.model.SeriesDetailsResult
import com.lcplayer.windows.model.SeriesStreamsResult
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class XtreamSeriesClientTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var seriesClient: XtreamSeriesClient

    @BeforeTest
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        seriesClient = XtreamSeriesClient()
    }

    @AfterTest
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun testBuildSeriesCategoriesUrl() {
        val url = XtreamSeriesClient.buildSeriesCategoriesUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123"
        )
        assertEquals("http://servidor-teste.com:8080/player_api.php?username=usr123&password=pwd123&action=get_series_categories", url)
    }

    @Test
    fun testBuildSeriesUrlWithAndWithoutCategory() {
        val urlAll = XtreamSeriesClient.buildSeriesUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123"
        )
        assertEquals("http://servidor-teste.com:8080/player_api.php?username=usr123&password=pwd123&action=get_series", urlAll)

        val urlCat = XtreamSeriesClient.buildSeriesUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123",
            categoryId = "10"
        )
        assertEquals("http://servidor-teste.com:8080/player_api.php?username=usr123&password=pwd123&action=get_series&category_id=10", urlCat)
    }

    @Test
    fun testBuildSeriesStreamPlaybackUrlWithMkv() {
        val url = XtreamSeriesClient.buildSeriesStreamPlaybackUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123",
            episodeId = "ep101",
            extension = "mkv"
        )
        assertEquals("http://servidor-teste.com:8080/series/usr123/pwd123/ep101.mkv", url)
    }

    @Test
    fun testBuildSeriesStreamPlaybackUrlWithMp4() {
        val url = XtreamSeriesClient.buildSeriesStreamPlaybackUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123",
            episodeId = "ep102",
            extension = "mp4"
        )
        assertEquals("http://servidor-teste.com:8080/series/usr123/pwd123/ep102.mp4", url)
    }

    @Test
    fun testBuildSeriesStreamPlaybackUrlMissingExtensionDefaultsToMkv() {
        val urlNull = XtreamSeriesClient.buildSeriesStreamPlaybackUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123",
            episodeId = "ep103",
            extension = null
        )
        assertEquals("http://servidor-teste.com:8080/series/usr123/pwd123/ep103.mkv", urlNull)

        val urlBlank = XtreamSeriesClient.buildSeriesStreamPlaybackUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123",
            episodeId = "ep103",
            extension = "   "
        )
        assertEquals("http://servidor-teste.com:8080/series/usr123/pwd123/ep103.mkv", urlBlank)
    }

    @Test
    fun testBuildSeriesStreamPlaybackUrlInvalidParametersReturnsNull() {
        // DNS vazio
        kotlin.test.assertNull(
            XtreamSeriesClient.buildSeriesStreamPlaybackUrl("", "usr", "pwd", "ep101")
        )
        // Usuário vazio
        kotlin.test.assertNull(
            XtreamSeriesClient.buildSeriesStreamPlaybackUrl("http://servidor.com", "", "pwd", "ep101")
        )
        // Senha vazia
        kotlin.test.assertNull(
            XtreamSeriesClient.buildSeriesStreamPlaybackUrl("http://servidor.com", "usr", "", "ep101")
        )
        // Episódio ID vazio
        kotlin.test.assertNull(
            XtreamSeriesClient.buildSeriesStreamPlaybackUrl("http://servidor.com", "usr", "pwd", "   ")
        )
    }

    @Test
    fun testBuildSeriesStreamPlaybackUrlMalformedExtensionReturnsNull() {
        val urlMalformed1 = XtreamSeriesClient.buildSeriesStreamPlaybackUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123",
            episodeId = "ep101",
            extension = "mkv/exe"
        )
        kotlin.test.assertNull(urlMalformed1)

        val urlMalformed2 = XtreamSeriesClient.buildSeriesStreamPlaybackUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123",
            episodeId = "ep101",
            extension = "mkv?id=1"
        )
        kotlin.test.assertNull(urlMalformed2)
    }

    @Test
    fun testBuildSeriesStreamPlaybackUrlSpecialCharactersEncoding() {
        val url = XtreamSeriesClient.buildSeriesStreamPlaybackUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr@test.com",
            password = "pwd#123",
            episodeId = "ep_101+v2",
            extension = "mkv"
        )
        assertEquals("http://servidor-teste.com:8080/series/usr@test.com/pwd%23123/ep_101+v2.mkv", url)
    }

    @Test
    fun testFetchSeriesCategoriesSuccess() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        val jsonResponse = """
        [
          {"category_id": "10", "category_name": "Drama"},
          {"category_id": "20", "category_name": "Sci-Fi"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(jsonResponse)
        )

        val result = seriesClient.fetchSeriesCategories(serverUrl, "usr123", "pwd123")

        assertTrue(result is SeriesCategoriesResult.Success)
        assertEquals(2, result.categories.size)
        assertEquals("10", result.categories[0].id)
        assertEquals("Drama", result.categories[0].name)

        val request = mockWebServer.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(request)
        assertTrue(request.path?.contains("action=get_series_categories") == true)
    }

    @Test
    fun testFetchSeriesForCategorySuccess() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        val jsonResponse = """
        [
          {
            "series_id": "801",
            "name": "Breaking Bad",
            "cover": "http://img.com/breakingbad.jpg",
            "rating": "9.5",
            "genre": "Crime, Drama",
            "category_id": "10"
          }
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(jsonResponse)
        )

        val result = seriesClient.fetchSeriesForCategory(serverUrl, "usr123", "pwd123", "10", "Drama")

        assertTrue(result is SeriesStreamsResult.Success)
        assertEquals("10", result.categoryId)
        assertEquals(1, result.seriesList.size)

        val item = result.seriesList[0]
        assertEquals("801", item.seriesId)
        assertEquals("Breaking Bad", item.name)
        assertEquals("http://img.com/breakingbad.jpg", item.cover)
        assertEquals("Crime, Drama", item.genre)
    }

    @Test
    fun testFetchSeriesForCategoryFiltersOutOtherCategoriesWhenServerIgnoresParam() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        val mixedJsonResponse = """
        [
          {"series_id": "801", "name": "Breaking Bad", "category_id": "10"},
          {"series_id": "901", "name": "Stranger Things", "category_id": "20"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(mixedJsonResponse)
        )

        val result = seriesClient.fetchSeriesForCategory(serverUrl, "usr123", "pwd123", "10", "Drama")

        assertTrue(result is SeriesStreamsResult.Success)
        assertEquals("10", result.categoryId)
        assertEquals(1, result.seriesList.size)
        assertEquals("801", result.seriesList[0].seriesId)
    }

    @Test
    fun testFetchSeriesCategoriesHttp401AuthError() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error": "unauthorized"}""")
        )

        val result = seriesClient.fetchSeriesCategories(serverUrl, "usr123", "pwd123")

        assertTrue(result is SeriesCategoriesResult.AuthError)
        assertEquals("Autenticação recusada pelo servidor do provedor", result.displayMessage)
    }

    @Test
    fun testFetchSeriesDetailsSuccess() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        val detailsJson = """
        {
          "info": {
            "name": "Breaking Bad",
            "cover": "http://img.com/bb.jpg",
            "plot": "Um professor de química se transforma em um barão das drogas.",
            "genre": "Drama, Crime",
            "releaseDate": "2008",
            "rating": "9.5"
          },
          "seasons": [
            {"season_number": 1, "name": "Temporada 1", "episode_count": 2},
            {"season_number": 2, "name": "Temporada 2", "episode_count": 1}
          ],
          "episodes": {
            "1": [
              {"id": "ep101", "episode_num": 1, "title": "Piloto", "container_extension": "mkv"},
              {"id": "ep102", "episode_num": 2, "title": "Cat's in the Bag...", "container_extension": "mkv"}
            ],
            "2": [
              {"id": "ep201", "episode_num": 1, "title": "Seven Thirty-Seven", "container_extension": "mkv"}
            ]
          }
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(detailsJson)
        )

        val result = seriesClient.fetchSeriesDetails(serverUrl, "usr123", "pwd123", "801")

        assertTrue(result is SeriesDetailsResult.Success)
        val details = result.details
        assertEquals("801", details.seriesId)
        assertEquals("Breaking Bad", details.title)
        assertEquals("http://img.com/bb.jpg", details.cover)
        assertEquals("Drama, Crime", details.genre)
        assertEquals(2, details.seasons.size)
        assertEquals(1, details.seasons[0].seasonNumber)

        val season1Eps = details.episodesBySeason[1]
        assertNotNull(season1Eps)
        assertEquals(2, season1Eps.size)
        assertEquals("ep101", season1Eps[0].id)
        assertEquals("Piloto", season1Eps[0].title)

        val season2Eps = details.episodesBySeason[2]
        assertNotNull(season2Eps)
        assertEquals(1, season2Eps.size)
        assertEquals("ep201", season2Eps[0].id)
    }
}
