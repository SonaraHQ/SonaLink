package lavalink.server.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.source.ConfigurationPropertySources
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.SystemEnvironmentPropertySource

class ServerConfigTest {

    private fun bind(env: Map<String, Any>, yaml: Map<String, Any>) = Binder(
        ConfigurationPropertySources.from(
            listOf(SystemEnvironmentPropertySource("systemEnvironment", env), MapPropertySource("yaml", yaml))
        )
    ).bindOrCreate("lavalink.server", ServerConfig::class.java)

    @Test
    fun camelCaseFilterIsDisabledThroughEnvironment() {
        val config = bind(mapOf("LAVALINK_SERVER_FILTERS_CHANNEL_MIX" to "false", "LAVALINK_SERVER_FILTERS_VOLUME" to "false"), emptyMap())
        assertEquals(false, config.filters["channelMix"])
        assertEquals(false, config.filters["volume"])
    }

    @Test
    fun environmentOverridesYaml() {
        val config = bind(
            mapOf("LAVALINK_SERVER_FILTERS_CHANNEL_MIX" to "false"),
            mapOf("lavalink.server.filters.channelMix" to true, "lavalink.server.filters.lowPass" to false)
        )
        assertEquals(false, config.filters["channelMix"])
        assertEquals(false, config.filters["lowPass"])
    }

    @Test
    fun pluginFilterNamesAreKept() {
        val config = bind(emptyMap(), mapOf("lavalink.server.filters.low-pass" to false, "lavalink.server.filters[my.filter]" to false))
        assertEquals(false, config.filters["low-pass"])
        assertEquals(false, config.filters["my.filter"])
    }
}
