package com.lcplayer.windows.network

import com.lcplayer.windows.model.VodCategoriesResult
import com.lcplayer.windows.model.VodDetailsResult
import com.lcplayer.windows.model.VodStreamsResult
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class XtreamVodClientTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var vodClient: XtreamVodClient

    @BeforeTest
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        vodClient = XtreamVodClient()
    }

    @AfterTest
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun testBuildVodCategoriesUrl() {
        val url = XtreamVodClient.buildVodCategoriesUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123"
        )
        assertEquals("http://servidor-teste.com:8080/player_api.php?username=usr123&password=pwd123&action=get_vod_categories", url)
    }

    @Test
    fun testBuildVodStreamsUrlWithAndWithoutCategory() {
        val urlAll = XtreamVodClient.buildVodStreamsUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123"
        )
        assertEquals("http://servidor-teste.com:8080/player_api.php?username=usr123&password=pwd123&action=get_vod_streams", urlAll)

        val urlCat = XtreamVodClient.buildVodStreamsUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123",
            categoryId = "10"
        )
        assertEquals("http://servidor-teste.com:8080/player_api.php?username=usr123&password=pwd123&action=get_vod_streams&category_id=10", urlCat)
    }

    @Test
    fun testBuildVodStreamPlaybackUrl() {
        val url = XtreamVodClient.buildVodStreamPlaybackUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123",
            streamId = "501",
            extension = "mkv"
        )
        assertEquals("http://servidor-teste.com:8080/movie/usr123/pwd123/501.mkv", url)
    }

    @Test
    fun testFetchVodCategoriesSuccess() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        val jsonResponse = """
        [
          {"category_id": "1", "category_name": "Ação"},
          {"category_id": "2", "category_name": "Comédia"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(jsonResponse)
        )

        val result = vodClient.fetchVodCategories(serverUrl, "usr123", "pwd123")

        assertTrue(result is VodCategoriesResult.Success)
        assertEquals(2, result.categories.size)
        assertEquals("1", result.categories[0].id)
        assertEquals("Ação", result.categories[0].name)

        val request = mockWebServer.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(request)
        assertTrue(request.path?.contains("action=get_vod_categories") == true)
    }

    @Test
    fun testFetchVodStreamsForCategorySuccess() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        val jsonResponse = """
        [
          {
            "stream_id": "101",
            "name": "Matrix Resurrections",
            "stream_icon": "http://img.com/poster1.jpg",
            "rating": "8.5",
            "container_extension": "mkv",
            "category_id": "1"
          }
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(jsonResponse)
        )

        val result = vodClient.fetchVodStreamsForCategory(serverUrl, "usr123", "pwd123", "1", "Ação")

        assertTrue(result is VodStreamsResult.Success)
        assertEquals("1", result.categoryId)
        assertEquals(1, result.movies.size)

        val movie = result.movies[0]
        assertEquals("101", movie.streamId)
        assertEquals("Matrix Resurrections", movie.name)
        assertEquals("http://img.com/poster1.jpg", movie.streamIcon)
        assertEquals("mkv", movie.containerExtension)
    }

    @Test
    fun testFetchVodStreamsForCategoryFiltersOutOtherCategoriesWhenServerIgnoresParam() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        // Servidor ignora ?category_id=1 e retorna filmes misturados das categorias "1" e "2"
        val mixedJsonResponse = """
        [
          {"stream_id": "101", "name": "Matrix", "category_id": "1"},
          {"stream_id": "201", "name": "Se Beber Não Case", "category_id": "2"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(mixedJsonResponse)
        )

        val result = vodClient.fetchVodStreamsForCategory(serverUrl, "usr123", "pwd123", "1", "Ação")

        assertTrue(result is VodStreamsResult.Success)
        assertEquals("1", result.categoryId)
        // Confirma que a filtragem estrita isolou APENAS o filme de Categoria "1"
        assertEquals(1, result.movies.size)
        assertEquals("101", result.movies[0].streamId)
        assertEquals("Matrix", result.movies[0].name)
    }

    @Test
    fun testFetchVodStreamsForCategoryDirectQueryReturnsEmptyUsesFallback() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        // 1ª Resposta direta para ?category_id=2 retorna apenas um filme de categoria "1" (sem filmes da categoria "2")
        val directEmptyForCat2 = """
        [
          {"stream_id": "101", "name": "Matrix", "category_id": "1"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(directEmptyForCat2)
        )

        // 2ª Resposta para o fallback get_vod_streams geral
        val fallbackAllResponse = """
        [
          {"stream_id": "101", "name": "Matrix", "category_id": "1"},
          {"stream_id": "201", "name": "Se Beber Não Case", "category_id": "2"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(fallbackAllResponse)
        )

        val result = vodClient.fetchVodStreamsForCategory(serverUrl, "usr123", "pwd123", "2", "Comédia")

        assertTrue(result is VodStreamsResult.Success)
        assertEquals("2", result.categoryId)
        // Confirma que o fallback do Android obteve e isolou o filme '201' da categoria '2'
        assertEquals(1, result.movies.size)
        assertEquals("201", result.movies[0].streamId)
        assertEquals("Se Beber Não Case", result.movies[0].name)
    }

    @Test
    fun testFetchVodCategoriesHttp401AuthError() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error": "unauthorized"}""")
        )

        val result = vodClient.fetchVodCategories(serverUrl, "usr123", "pwd123")

        assertTrue(result is VodCategoriesResult.AuthError)
        assertEquals("Autenticação recusada pelo servidor do provedor", result.displayMessage)
    }

    @Test
    fun testFetchVodDetailsSuccess() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        val detailsJson = """
        {
          "info": {
            "name": "Interestelar",
            "movie_image": "http://img.com/poster.jpg",
            "plot": "Uma equipe de exploradores viaja através de um buraco de minhoca no espaço.",
            "cast": "Matthew McConaughey, Anne Hathaway",
            "director": "Christopher Nolan",
            "genre": "Ficção Científica",
            "release_date": "2014",
            "duration": "169 min",
            "rating": "8.7",
            "container_extension": "mkv"
          }
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(detailsJson)
        )

        val result = vodClient.fetchVodDetails(serverUrl, "usr123", "pwd123", "501")

        assertTrue(result is VodDetailsResult.Success)
        val details = result.details
        assertEquals("501", details.streamId)
        assertEquals("Interestelar", details.title)
        assertEquals("http://img.com/poster.jpg", details.movieImage)
        assertEquals("Uma equipe de exploradores viaja através de um buraco de minhoca no espaço.", details.plot)
        assertEquals("Christopher Nolan", details.director)
        assertEquals("Ficção Científica", details.genre)
        assertEquals("8.7", details.rating)
        assertEquals("mkv", details.containerExtension)
    }
}
