package lavalink.server.metrics;

import io.prometheus.metrics.expositionformats.PrometheusTextFormatWriter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import io.prometheus.metrics.model.registry.PrometheusRegistry;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * Created by napster on 18.10.17. - Copied from Quarterdeck on 20.05.2018
 * <p>
 * Used to expose the prometheus metrics. Some code copied from prometheus' own MetricsServlet
 */
@RestController
@RequestMapping("${metrics.prometheus.endpoint:/metrics}")
@ConditionalOnBean(PrometheusMetrics.class)
public class PrometheusMetricsController {

    private final PrometheusTextFormatWriter writer = PrometheusTextFormatWriter.create();

    @GetMapping(produces = PrometheusTextFormatWriter.CONTENT_TYPE)
    public ResponseEntity<String> getMetrics(@RequestParam(name = "name[]", required = false) String[] includedParam)
            throws IOException {
        PrometheusRegistry registry = PrometheusRegistry.defaultRegistry;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        writer.write(output, includedParam == null ? registry.scrape() : registry.scrape(Arrays.asList(includedParam)::contains));
        return new ResponseEntity<>(output.toString(StandardCharsets.UTF_8), HttpStatus.OK);
    }
}
