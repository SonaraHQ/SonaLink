package lavalink.server.metrics

import io.prometheus.metrics.core.metrics.Counter
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component

@Component
@ConditionalOnProperty("metrics.prometheus.enabled")
class SearchMetrics {

    companion object {
        /* upstream also has a guild_id label, left out because it adds a series for every guild that ever played something */
        private val plays: Counter = Counter.builder()
            .name("lavalink_tracks_played_total")
            .help("Total number of tracks played by source")
            .labelNames("source")
            .register()

        private val loadResults: Counter = Counter.builder()
            .name("lavalink_item_load_results_total")
            .help("Total number of audio item load results by source and result type")
            .labelNames("source", "result")
            .register()
    }

    fun recordPlay(source: String) = plays.labelValues(source).inc()

    fun recordLoadResult(source: String, result: String) = loadResults.labelValues(source, result).inc()
}
