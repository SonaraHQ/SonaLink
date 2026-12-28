package lavalink.server.io

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import lavalink.server.config.RequestLoggingConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.slf4j.LoggerFactory
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse

class RequestLoggingFilterTest {

    /* the third one is cut in the middle of the token */
    @ParameterizedTest
    @CsvSource(
        delimiter = '|', quoteCharacter = '`', value = [
            """/v4/sessions/a/players/1 | {"voice":{"token":"abc123","endpoint":"a.discord.media"},"volume":50} | 100 | {"voice":{"token":"***","endpoint":"a.discord.media"},"volume":50}""",
            """/v4/sessions/a/players/1 | {"voice": {"endpoint": "a", "token" : "abc123"}} | 100 | {"voice": {"endpoint": "a", "token" : "***"}}""",
            """/v4/sessions/a/players/1 | {"voice":{"token":"abc123"}} | 22 | {"voice":{"token":"***""",
            """/v4/sessions/a/players/1 | {"track":{"encoded":"token"},"paused":true} | 100 | {"track":{"encoded":"token"},"paused":true}""",
            """/youtube | {"refreshToken":"1//abc123","poToken":"abc123","visitorData":"def456"} | 100 | {"refreshToken":"***","poToken":"***","visitorData":"def456"}""",
            """/v4/sonara/config | {"deezer":{"arl":"abc123"}} | 100 | ***"""
        ]
    )
    fun hidesSecrets(uri: String, payload: String, maxLength: Int, logged: String) {
        val logger = LoggerFactory.getLogger(RequestLoggingFilter::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        logger.addAppender(appender)

        val request = MockHttpServletRequest("PATCH", uri).apply { setContent(payload.toByteArray()) }
        RequestLoggingFilter(RequestLoggingConfig(maxPayloadLength = maxLength)).doFilter(request, MockHttpServletResponse()) { read, _ ->
            assertEquals(payload, read.inputStream.readAllBytes().decodeToString())
        }
        logger.detachAppender(appender)

        assertEquals("PATCH $uri, payload=$logged", appender.list.single().formattedMessage)
    }

    @Test
    fun hidesRefreshTokenOfThePath() {
        val logger = LoggerFactory.getLogger(RequestLoggingFilter::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        logger.addAppender(appender)

        val request = MockHttpServletRequest("GET", "/youtube/oauth/1%2F%2Fabc123")
        RequestLoggingFilter(RequestLoggingConfig()).doFilter(request, MockHttpServletResponse()) { _, _ -> }
        logger.detachAppender(appender)

        assertEquals("GET /youtube/oauth/***", appender.list.single().formattedMessage)
    }
}
