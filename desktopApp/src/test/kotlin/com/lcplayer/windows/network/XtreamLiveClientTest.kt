package com.lcplayer.windows.network

import com.lcplayer.windows.model.LiveCategoriesResult
import com.lcplayer.windows.model.LiveStreamsResult
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class XtreamLiveClientTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var client: XtreamLiveClient

    @BeforeTest
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        client = XtreamLiveClient()
    }

    @AfterTest
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun testBuildUrlsEncodesCredentialsCorrectly() {
        val urlCat = XtreamLiveClient.buildCategoryUrl("http://servidor.com:8080", "user@test", "pass#123", "get_live_categories")
        assertTrue(urlCat.contains("username=user%40test"))
        assertTrue(urlCat.contains("password=pass%23123"))
        assertTrue(urlCat.contains("action=get_live_categories"))

        val urlStreams = XtreamLiveClient.buildLiveStreamsUrl("http://servidor.com:8080", "user", "pass", "10")
        assertTrue(urlStreams.contains("action=get_live_streams"))
        assertTrue(urlStreams.contains("category_id=10"))
    }

    @Test
    fun testExtractSafeHostRemovesCredentialsAndQuery() {
        val safe1 = XtreamLiveClient.extractSafeHost("http://servidor.com:8080/player_api.php")
        assertEquals("servidor.com", safe1)

        val safe2 = XtreamLiveClient.extractSafeHost("https://sub.dominio.net/path")
        assertEquals("sub.dominio.net", safe2)
    }

    @Test
    fun testFetchLiveCategoriesSuccess() {
        val baseUrl = mockWebServer.url("/").toString()
        val json = """
        [
          {"category_id": "1", "category_name": "Variedades"},
          {"category_id": "2", "category_name": "Esportes"}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(json)
        )

        val result = client.fetchLiveCategories(baseUrl, "testuser", "testpass")

        assertTrue(result is LiveCategoriesResult.Success)
        assertEquals(2, result.categories.size)
        assertEquals("1", result.categories[0].id)
        assertEquals("Variedades", result.categories[0].name)

        val req = mockWebServer.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(req)
        assertTrue(req.path?.contains("action=get_live_categories") == true)
    }

    @Test
    fun testFetchLiveCategoriesAuthErrorWhenUserAuthZero() {
        val baseUrl = mockWebServer.url("/").toString()
        val json = """{"user_info": {"auth": 0}, "status": "error"}"""

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(json)
        )

        val result = client.fetchLiveCategories(baseUrl, "user", "pass")

        assertTrue(result is LiveCategoriesResult.AuthError)
        assertEquals("Autenticação inválida na lista informada", result.displayMessage)
    }

    @Test
    fun testFetchLiveStreamsForCategoryDirectSuccessAndFilter() {
        val baseUrl = mockWebServer.url("/").toString()
        val json = """
        [
          {"stream_id": "1001", "name": "Canal 1 HD", "stream_icon": "http://img.com/1.png", "category_id": "10", "num": 1},
          {"stream_id": "1002", "name": "Canal 2 HD", "stream_icon": "http://img.com/2.png", "category_id": "10", "num": 2},
          {"stream_id": "1003", "name": "Canal Outra Categoria", "stream_icon": null, "category_id": "20", "num": 3}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(json)
        )

        val result = client.fetchLiveStreamsForCategory(baseUrl, "user", "pass", "10", "Esportes")

        assertTrue(result is LiveStreamsResult.Success)
        assertEquals("10", result.categoryId)
        assertEquals("Esportes", result.categoryName)
        assertEquals(2, result.channels.size)
        assertEquals("1001", result.channels[0].streamId)
        assertEquals("Canal 1 HD", result.channels[0].name)
        assertEquals("http://img.com/1.png", result.channels[0].streamIcon)

        val req = mockWebServer.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(req)
        assertTrue(req.path?.contains("category_id=10") == true)
    }

    @Test
    fun testFetchLiveStreamsForCategoryFallbackWhenDirectReturnsEmpty() {
        val baseUrl = mockWebServer.url("/").toString()

        // 1ª resposta (direta por category_id=10): vazia []
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("[]")
        )

        // 2ª resposta (fallback geral get_live_streams): contém o canal da categoria 10
        val fallbackJson = """
        [
          {"stream_id": "2001", "name": "Canal Fallback", "stream_icon": "http://img.com/f.png", "category_id": "10", "num": 1}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(fallbackJson)
        )

        val result = client.fetchLiveStreamsForCategory(baseUrl, "user", "pass", "10", "Gerais")

        assertTrue(result is LiveStreamsResult.Success)
        assertEquals(1, result.channels.size)
        assertEquals("2001", result.channels[0].streamId)

        // Confirma que foram feitas exatamente duas requisições: 1 direta + 1 fallback
        assertEquals(2, mockWebServer.requestCount)
    }

    @Test
    fun testFetchLiveStreamsForCategoryFallbackWhenDirectReturnsOtherCategoriesOnly() {
        val baseUrl = mockWebServer.url("/").toString()

        // 1ª resposta (direta por category_id=10): contém apenas canais de outra categoria (category_id=99)
        val directJson = """
        [
          {"stream_id": "9001", "name": "Canal de Outra Categoria", "category_id": "99", "num": 1}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(directJson)
        )

        // 2ª resposta (fallback geral get_live_streams): contém o canal da categoria 10
        val fallbackJson = """
        [
          {"stream_id": "2001", "name": "Canal Relevante da Categoria 10", "category_id": "10", "num": 1}
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(fallbackJson)
        )

        val result = client.fetchLiveStreamsForCategory(baseUrl, "user", "pass", "10", "Gerais")

        assertTrue(result is LiveStreamsResult.Success)
        assertEquals(1, result.channels.size)
        assertEquals("2001", result.channels[0].streamId)

        // Garante que o fallback foi executado
        assertEquals(2, mockWebServer.requestCount)
    }

    @Test
    fun testFetchLiveStreamsForCategoryFallbackNetworkErrorDoesNotReturnEmptySuccess() {
        val baseUrl = mockWebServer.url("/").toString()

        // 1ª resposta (direta): vazia []
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("[]")
        )

        // 2ª resposta (fallback): HTTP 503 Service Unavailable
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(503)
                .setBody("""{"error": "unavailable"}""")
        )

        val result = client.fetchLiveStreamsForCategory(baseUrl, "user", "pass", "10", "Gerais")

        assertTrue(result is LiveStreamsResult.NetworkError)
        assertEquals("Servidor retornou erro HTTP 503", result.displayMessage)
    }

    @Test
    fun testInvalidDnsOrMalformedUrlHandledSafelyWithoutExposingCredentials() {
        val badDns = "http://invalid dns name:8080"
        val secretUser = "secretUser123"
        val secretPass = "secretPass456"

        val catResult = client.fetchLiveCategories(badDns, secretUser, secretPass)
        assertTrue(catResult is LiveCategoriesResult.NetworkError)
        assertFalse(catResult.displayMessage.contains(secretUser), "Mensagem de erro não deve conter o usuário")
        assertFalse(catResult.displayMessage.contains(secretPass), "Mensagem de erro não deve conter a senha")

        val streamsResult = client.fetchLiveStreamsForCategory(badDns, secretUser, secretPass, "10", "Gerais")
        assertTrue(streamsResult is LiveStreamsResult.NetworkError)
        assertFalse(streamsResult.displayMessage.contains(secretUser), "Mensagem de erro não deve conter o usuário")
        assertFalse(streamsResult.displayMessage.contains(secretPass), "Mensagem de erro não deve conter a senha")
    }

    @Test
    fun testEmptyCredentialsReturnAuthErrorWithoutNetworkCall() {
        val resultCat = client.fetchLiveCategories("", "", "")
        assertTrue(resultCat is LiveCategoriesResult.AuthError)

        val resultStreams = client.fetchLiveStreamsForCategory("", "", "", "1", "Gerais")
        assertTrue(resultStreams is LiveStreamsResult.AuthError)

        assertEquals(0, mockWebServer.requestCount)
    }
}
