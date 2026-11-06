package com.lcplayer.windows.network

import com.lcplayer.windows.model.ShortEpgFetchResult
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class XtreamEpgClientTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var epgClient: XtreamEpgClient

    @BeforeTest
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        epgClient = XtreamEpgClient()
    }

    @AfterTest
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun testBuildShortEpgUrl() {
        val url = XtreamEpgClient.buildShortEpgUrl(
            dns = "http://servidor-teste.com:8080/",
            username = "usr123",
            password = "pwd123",
            streamId = "1001",
            limit = 2
        )
        assertEquals("http://servidor-teste.com:8080/player_api.php?username=usr123&password=pwd123&action=get_short_epg&stream_id=1001&limit=2", url)
    }

    @Test
    fun testBuildShortEpgUrlInvalidParametersReturnNull() {
        assertNull(XtreamEpgClient.buildShortEpgUrl("", "usr", "pwd", "1001"))
        assertNull(XtreamEpgClient.buildShortEpgUrl("http://dns.com", "", "pwd", "1001"))
        assertNull(XtreamEpgClient.buildShortEpgUrl("http://dns.com", "usr", "", "1001"))
        assertNull(XtreamEpgClient.buildShortEpgUrl("http://dns.com", "usr", "pwd", "   "))
        assertNull(XtreamEpgClient.buildShortEpgUrl("invalid_dns", "usr", "pwd", "1001"))
    }

    @Test
    fun testDecodeBase64IfNeeded() {
        // Texto plano sem codificação
        assertEquals("Jornal da Noite", XtreamEpgClient.decodeBase64IfNeeded("Jornal da Noite"))

        // Texto codificado em Base64 ("Jornal da Noite" -> "Sm9ybmFsIGRhIE5vaXRl")
        assertEquals("Jornal da Noite", XtreamEpgClient.decodeBase64IfNeeded("Sm9ybmFsIGRhIE5vaXRl"))

        // Nulo ou vazio
        assertEquals("", XtreamEpgClient.decodeBase64IfNeeded(null))
        assertEquals("", XtreamEpgClient.decodeBase64IfNeeded("   "))
    }

    @Test
    fun testFormatTimestampToLocalTime() {
        // Timestamp conhecido: 1700000000 -> "2023-11-14 ..."
        val formatted = XtreamEpgClient.formatTimestampToLocalTime(1700000000L)
        assertNotNull(formatted)
        assertTrue(formatted.matches(Regex("^\\d{2}:\\d{2}\$")), "Horário formatado deve corresponder ao formato HH:mm")

        assertNull(XtreamEpgClient.formatTimestampToLocalTime(null))
        assertNull(XtreamEpgClient.formatTimestampToLocalTime(0L))
    }

    @Test
    fun testFetchShortEpgSuccessWithEpgListings() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        val jsonResponse = """
        {
          "epg_listings": [
            {
              "id": "1",
              "title": "Jornal Nacional",
              "description": "Notícias do Brasil e do mundo",
              "start_timestamp": 1700000000,
              "stop_timestamp": 1700003600,
              "now_playing": 1
            },
            {
              "id": "2",
              "title": "Novela das Nove",
              "description": "Capítulo inédito",
              "start_timestamp": 1700003600,
              "stop_timestamp": 1700007200,
              "now_playing": 0
            }
          ]
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(jsonResponse)
        )

        val result = epgClient.fetchShortEpg(serverUrl, "usr123", "pwd123", "1001")

        assertTrue(result is ShortEpgFetchResult.Success)
        assertEquals("1001", result.streamId)

        val curProg = result.currentProgram
        assertNotNull(curProg)
        assertEquals("Jornal Nacional", curProg.title)
        assertEquals("Notícias do Brasil e do mundo", curProg.description)
        assertTrue(curProg.isNowPlaying)

        val nextProg = result.nextProgram
        assertNotNull(nextProg)
        assertEquals("Novela das Nove", nextProg.title)

        val request = mockWebServer.takeRequest(2, TimeUnit.SECONDS)
        assertNotNull(request)
        assertTrue(request.path?.contains("action=get_short_epg") == true)
        assertTrue(request.path?.contains("stream_id=1001") == true)
    }

    @Test
    fun testFetchShortEpgSuccessWithBase64Content() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        // "Globo Esporte" em Base64 = "R2xvYm8gRXNwb3J0ZQ=="
        // "Edição Especial" em Base64 = "RWRpw6fDo28gRXNwZWNpYWw="
        val jsonResponse = """
        {
          "epg_listings": [
            {
              "id": "10",
              "title": "R2xvYm8gRXNwb3J0ZQ==",
              "description": "RWRpw6fDo28gRXNwZWNpYWw=",
              "start_timestamp": 1700000000,
              "stop_timestamp": 1700003600,
              "now_playing": 1
            }
          ]
        }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(jsonResponse)
        )

        val result = epgClient.fetchShortEpg(serverUrl, "usr123", "pwd123", "1001")

        assertTrue(result is ShortEpgFetchResult.Success)
        val curProg = result.currentProgram
        assertNotNull(curProg)
        assertEquals("Globo Esporte", curProg.title)
        assertEquals("Edição Especial", curProg.description)
    }

    @Test
    fun testFetchShortEpgSuccessWithDirectArray() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        val jsonResponse = """
        [
          {
            "id": "20",
            "title": "Programa do Array Directo",
            "description": "Descrição do teste",
            "start_timestamp": 1700000000,
            "stop_timestamp": 1700003600
          }
        ]
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(jsonResponse)
        )

        val result = epgClient.fetchShortEpg(serverUrl, "usr123", "pwd123", "2002")

        assertTrue(result is ShortEpgFetchResult.Success)
        assertEquals("2002", result.streamId)
        val curProg = result.currentProgram
        assertNotNull(curProg)
        assertEquals("Programa do Array Directo", curProg.title)
    }

    @Test
    fun testFetchShortEpgEmptyResponse() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        val jsonResponse = """{"epg_listings": []}"""

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(jsonResponse)
        )

        val result = epgClient.fetchShortEpg(serverUrl, "usr123", "pwd123", "3003")

        assertTrue(result is ShortEpgFetchResult.Success)
        assertEquals("3003", result.streamId)
        assertNull(result.currentProgram)
        assertNull(result.nextProgram)
    }

    @Test
    fun testFetchShortEpgHttp401AuthError() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error": "unauthorized"}""")
        )

        val result = epgClient.fetchShortEpg(serverUrl, "usr123", "pwd123", "1001")

        assertTrue(result is ShortEpgFetchResult.Error)
        assertEquals("1001", result.streamId)
        assertEquals("Autenticação recusada pelo servidor do provedor", result.message)
        assertFalse(result.message.contains("usr123"), "Mensagem de erro não deve expor o usuário")
        assertFalse(result.message.contains("pwd123"), "Mensagem de erro não deve expor a senha")
    }

    @Test
    fun testFetchShortEpgHttp500ServerError() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(500)
                .setBody("""{"error": "internal error"}""")
        )

        val result = epgClient.fetchShortEpg(serverUrl, "usr123", "pwd123", "1001")

        assertTrue(result is ShortEpgFetchResult.Error)
        assertEquals("Servidor do provedor retornou erro HTTP 500", result.message)
    }

    @Test
    fun testFetchShortEpgMalformedJson() {
        val serverUrl = mockWebServer.url("/").toString().trimEnd('/')

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("resposta_invalid_nao_json")
        )

        val result = epgClient.fetchShortEpg(serverUrl, "usr123", "pwd123", "1001")

        assertTrue(result is ShortEpgFetchResult.Error)
        assertEquals("Formato EPG não reconhecido pelo servidor", result.message)
    }
}
