package lavalink.server.io

import jakarta.servlet.http.HttpServletRequest
import lavalink.server.config.RequestLoggingConfig
import org.slf4j.LoggerFactory
import org.springframework.web.filter.AbstractRequestLoggingFilter

class RequestLoggingFilter(
    private val requestLoggingConfig: RequestLoggingConfig
) : AbstractRequestLoggingFilter() {

    companion object {
        private val log = LoggerFactory.getLogger(RequestLoggingFilter::class.java)

        private val SECRET = Regex("(\"(?:token|refreshToken|poToken)\"\\s*:\\s*\"|/youtube/oauth/)[^\",?]*")
    }

    init {
        isIncludeClientInfo = requestLoggingConfig.includeClientInfo
        isIncludeHeaders = requestLoggingConfig.includeHeaders
        isIncludeQueryString = requestLoggingConfig.includeQueryString
        isIncludePayload = requestLoggingConfig.includePayload
        maxPayloadLength = requestLoggingConfig.maxPayloadLength
        setBeforeMessagePrefix(">> ")
        setBeforeMessageSuffix("")
        setAfterMessagePrefix("")
        setAfterMessageSuffix("")
    }

    /* a voice token lets anyone take the place of the bot in the channel, and the youtube plugin also takes its token in the path */
    override fun createMessage(request: HttpServletRequest, prefix: String, suffix: String): String =
        super.createMessage(request, prefix, suffix).replace(SECRET, "$1***")

    /* the config of SonaraSrc is full of keys */
    override fun getMessagePayload(request: HttpServletRequest): String? =
        super.getMessagePayload(request)?.let { if ("/v4/sonara/config" in request.requestURI) "***" else it }

    override fun beforeRequest(request: HttpServletRequest, message: String) {
        if (!requestLoggingConfig.beforeRequest) {
            return
        }
        log.info(message)
    }

    override fun afterRequest(request: HttpServletRequest, message: String) {
        log.info(message)
    }
}