package com.lcplayer.windows.network

import com.lcplayer.windows.model.SeriesCategoriesResult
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
}
