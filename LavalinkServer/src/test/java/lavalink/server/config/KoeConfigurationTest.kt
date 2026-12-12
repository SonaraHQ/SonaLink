package lavalink.server.config

import moe.kyokobot.koe.codec.DefaultCodecRegistry
import moe.kyokobot.koe.experimental.KoeOptionsExperimental
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KoeConfigurationTest {

    private val modes = listOf("aead_xchacha20_poly1305_rtpsize", "aead_aes256_gcm_rtpsize")

    /* without a buffer no native queue threads are started, they would keep running next to UdpQueueTimestampTest */
    private fun options(configure: KoeConfig.() -> Unit = {}): KoeOptionsExperimental {
        val config = ServerConfig().apply {
            bufferDurationMs = 0
            koe.configure()
        }
        val options = KoeConfiguration(config).koeOptions() as KoeOptionsExperimental
        options.eventLoopGroup.shutdownGracefully()
        return options
    }

    /* the experimental builder must not change what nodes without a koe section get */
    @Test
    fun defaultsStayTheSame() {
        val options = options()

        assertEquals(DefaultCodecRegistry::class.java, options.codecRegistry.javaClass)
        assertTrue(options.isSendSpeakingStop)
        assertTrue(options.isDeafened)
        assertTrue(options.isEnableDAVELogSink)
        assertTrue(options.isVerifyWSSHostname)
        assertEquals(10_000, options.gatewayConnectTimeout)
    }

    @Test
    fun picksConfiguredCipher() {
        val preferring = options {
            cipherPreferencePolicy = CipherPreferencePolicyType.PREFERRING
            ciphers = modes.reversed()
        }
        val serverOrder = options { cipherPreferencePolicy = CipherPreferencePolicyType.SERVER_ORDER }

        assertEquals(modes[1], preferring.cipherPreferencePolicy.select(modes, modes.toSet()))
        assertEquals(modes[0], serverOrder.cipherPreferencePolicy.select(modes, modes.toSet()))
    }

    @Test
    fun passesOptionsOn() {
        val options = options {
            daveLogging = false
            gatewayConnectTimeoutMs = 5000
            verifyWSSHostname = false
        }

        assertFalse(options.isEnableDAVELogSink)
        assertFalse(options.isVerifyWSSHostname)
        assertEquals(5000, options.gatewayConnectTimeout)
    }
}
