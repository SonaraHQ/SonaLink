package lavalink.server.config

import org.springframework.boot.web.embedded.undertow.UndertowServletWebServerFactory
import org.springframework.boot.web.embedded.undertow.UndertowDeploymentInfoCustomizer
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry
import org.springframework.web.socket.config.annotation.WebSocketConfigurer
import org.springframework.web.socket.config.annotation.EnableWebSocket
import org.springframework.boot.web.server.WebServerFactoryCustomizer
import org.springframework.web.bind.annotation.RestController
import org.springframework.context.annotation.Configuration
import org.springframework.web.bind.annotation.GetMapping
import io.undertow.websockets.jsr.WebSocketDeploymentInfo
import org.springframework.context.annotation.Bean
import io.undertow.server.DefaultByteBufferPool
import lavalink.server.io.HandshakeInterceptorImpl
import org.springframework.core.Ordered
import lavalink.server.io.SocketServer
import org.slf4j.LoggerFactory

@Configuration
@EnableWebSocket
@RestController
class WebsocketConfig(
    private val server: SocketServer,
    private val handshakeInterceptor: HandshakeInterceptorImpl,
) : WebSocketConfigurer {

    companion object {
        private val log = LoggerFactory.getLogger(WebsocketConfig::class.java)
    }

    override fun registerWebSocketHandlers(registry: WebSocketHandlerRegistry) {
        registry.addHandler(server, "/v4/websocket").addInterceptors(handshakeInterceptor)
    }

    @Bean
    fun websocketBufferPoolCustomizer(): WebServerFactoryCustomizer<UndertowServletWebServerFactory> =
        object : WebServerFactoryCustomizer<UndertowServletWebServerFactory>, Ordered {
            override fun getOrder() = 1

            override fun customize(factory: UndertowServletWebServerFactory) {
                factory.addDeploymentInfoCustomizers(UndertowDeploymentInfoCustomizer { info ->
                    val webSocketInfo = info.servletContextAttributes[WebSocketDeploymentInfo.ATTRIBUTE_NAME]
                    if (webSocketInfo is WebSocketDeploymentInfo) webSocketInfo.setBuffers(DefaultByteBufferPool(true, 1024, 100, 12))
                })
            }
        }

    @GetMapping("/", "/v3/websocket")
    fun oldWebsocket() {
        log.warn("This is the old Lavalink websocket endpoint. Please use /v4/websocket instead. If you are using a client library, please update it to a Lavalink v4 compatible version or use Lavalink v3 instead.")
    }
}
