package lavalink.server.bootstrap

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

class PluginManagerTest {

    @TempDir
    lateinit var directory: File

    private val config by lazy {
        PluginsConfig().apply {
            pluginsDir = directory.path
            // nothing listens on port 1
            plugins = listOf(PluginDeclaration("com.example:test-plugin:2.0.0", "http://127.0.0.1:1"))
        }
    }

    @Test
    fun startsWhenRepositoryIsUnreachable() {
        val manager = PluginManager(config)

        assertEquals(emptyList<String>(), manager.pluginManifests.filter { it.name == "test-plugin" }.map { it.version })
        assertEquals(emptyList<String>(), directory.list()!!.toList())
    }

    @Test
    fun keepsInstalledVersionWhenUpdateCannotBeDownloaded() {
        JarOutputStream(File(directory, "test-plugin-1.0.0.jar").outputStream()).use {
            it.putNextEntry(JarEntry("lavalink-plugins/test-plugin.properties"))
            it.write("name=test-plugin\npath=com.example\nversion=1.0.0\n".toByteArray())
        }

        val manager = PluginManager(config)
        (manager.classLoader as AutoCloseable).close()

        assertEquals(listOf("1.0.0"), manager.pluginManifests.filter { it.name == "test-plugin" }.map { it.version })
    }
}
