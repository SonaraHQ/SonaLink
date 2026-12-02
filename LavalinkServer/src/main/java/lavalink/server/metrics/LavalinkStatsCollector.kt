package lavalink.server.metrics

import io.prometheus.metrics.model.snapshots.GaugeSnapshot.GaugeDataPointSnapshot
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import io.prometheus.metrics.model.registry.PrometheusRegistry
import io.prometheus.metrics.model.snapshots.MetricSnapshots
import io.prometheus.metrics.model.registry.MultiCollector
import io.prometheus.metrics.model.snapshots.GaugeSnapshot
import org.springframework.stereotype.Component
import lavalink.server.io.StatsCollector
import org.slf4j.LoggerFactory

@Component
@ConditionalOnProperty("metrics.prometheus.enabled") // Only create this if prometheus is enabled
class LavalinkStatsCollector(
    private val statsProvider: StatsCollector
) : MultiCollector {

    companion object {
        private val log = LoggerFactory.getLogger(LavalinkStatsCollector::class.java)

        private const val PREFIX = "lavalink_" // prefix for all ll metrics

        private const val PLAYERS_METRIC_NAME = PREFIX + "players_total"
        private const val PLAYERS_HELP = "Total number of players connected."
        private const val PLAYING_PLAYERS_METRIC_NAME = PREFIX + "playing_players_total"
        private const val PLAYING_PLAYERS_HELP = "Number of players currently playing audio."
        private const val UPTIME_METRIC_NAME = PREFIX + "uptime_milliseconds"
        private const val UPTIME_HELP = "Uptime of the node in milliseconds."

        private const val MEMORY_FREE_METRIC_NAME = PREFIX + "memory_free_bytes"
        private const val MEMORY_USED_METRIC_NAME = PREFIX + "memory_used_bytes"
        private const val MEMORY_ALLOCATED_METRIC_NAME = PREFIX + "memory_allocated_bytes"
        private const val MEMORY_RESERVABLE_METRIC_NAME = PREFIX + "memory_reservable_bytes"
        private const val MEMORY_HELP = "Memory statistics in bytes."

        private const val CPU_CORES_METRIC_NAME = PREFIX + "cpu_cores"
        private const val CPU_SYSTEM_LOAD_METRIC_NAME = PREFIX + "cpu_system_load_percentage"
        private const val CPU_LAVALINK_LOAD_METRIC_NAME = PREFIX + "cpu_lavalink_load_percentage"
        private const val CPU_HELP = "CPU statistics."
    }

    init {
        // Register with the default Prometheus registry
        PrometheusRegistry.defaultRegistry.register(this)
        log.info("Lavalink custom stats collector registered with Prometheus.")
    }

    override fun collect(): MetricSnapshots {
        // Since we don't have a context, framestats will be null and we can ignore them
        val stats = statsProvider.retrieveStats(null)
        val memory = stats.memory
        val cpu = stats.cpu

        return MetricSnapshots.builder()
            .metricSnapshot(GaugeSnapshot.builder().name(PLAYERS_METRIC_NAME).help(PLAYERS_HELP).dataPoint(GaugeDataPointSnapshot.builder().value(stats.players.toDouble()).build()).build())
            .metricSnapshot(GaugeSnapshot.builder().name(PLAYING_PLAYERS_METRIC_NAME).help(PLAYING_PLAYERS_HELP).dataPoint(GaugeDataPointSnapshot.builder().value(stats.playingPlayers.toDouble()).build()).build())
            .metricSnapshot(GaugeSnapshot.builder().name(UPTIME_METRIC_NAME).help(UPTIME_HELP).dataPoint(GaugeDataPointSnapshot.builder().value(stats.uptime.toDouble()).build()).build())
            .metricSnapshot(GaugeSnapshot.builder().name(MEMORY_FREE_METRIC_NAME).help("$MEMORY_HELP (Free)").dataPoint(GaugeDataPointSnapshot.builder().value(memory.free.toDouble()).build()).build())
            .metricSnapshot(GaugeSnapshot.builder().name(MEMORY_USED_METRIC_NAME).help("$MEMORY_HELP (Used)").dataPoint(GaugeDataPointSnapshot.builder().value(memory.used.toDouble()).build()).build())
            .metricSnapshot(GaugeSnapshot.builder().name(MEMORY_ALLOCATED_METRIC_NAME).help("$MEMORY_HELP (Allocated)").dataPoint(GaugeDataPointSnapshot.builder().value(memory.allocated.toDouble()).build()).build())
            .metricSnapshot(GaugeSnapshot.builder().name(MEMORY_RESERVABLE_METRIC_NAME).help("$MEMORY_HELP (Reservable)").dataPoint(GaugeDataPointSnapshot.builder().value(memory.reservable.toDouble()).build()).build())
            .metricSnapshot(GaugeSnapshot.builder().name(CPU_CORES_METRIC_NAME).help("$CPU_HELP (Cores)").dataPoint(GaugeDataPointSnapshot.builder().value(cpu.cores.toDouble()).build()).build())
            .metricSnapshot(GaugeSnapshot.builder().name(CPU_SYSTEM_LOAD_METRIC_NAME).help("$CPU_HELP (System Load)").dataPoint(GaugeDataPointSnapshot.builder().value(cpu.systemLoad).build()).build())
            .metricSnapshot(GaugeSnapshot.builder().name(CPU_LAVALINK_LOAD_METRIC_NAME).help("$CPU_HELP (LL Load)").dataPoint(GaugeDataPointSnapshot.builder().value(cpu.lavalinkLoad).build()).build())
            .build()
    }
}