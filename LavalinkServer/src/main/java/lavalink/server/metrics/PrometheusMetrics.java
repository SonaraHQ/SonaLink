package lavalink.server.metrics;

import io.prometheus.metrics.instrumentation.jvm.JvmMetrics;
import io.prometheus.metrics.core.datapoints.CounterDataPoint;
import io.prometheus.metrics.core.metrics.Counter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.core.AppenderBase;
import ch.qos.logback.classic.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.management.NotificationEmitter;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;

/**
 * Created by napster on 08.05.18.
 */
@Component
@ConditionalOnProperty("metrics.prometheus.enabled")
public class PrometheusMetrics {

    private static final Logger log = LoggerFactory.getLogger(PrometheusMetrics.class);

    public PrometheusMetrics() {

        //log metrics
        Counter logEvents = Counter.builder()
                .name("logback_appender")
                .help("Logback log statements at various log levels")
                .labelNames("level")
                .register();
        CounterDataPoint trace = logEvents.labelValues("trace"), debug = logEvents.labelValues("debug"),
                info = logEvents.labelValues("info"), warn = logEvents.labelValues("warn"), error = logEvents.labelValues("error");
        AppenderBase<ILoggingEvent> prometheusAppender = new AppenderBase<>() {
            @Override
            protected void append(ILoggingEvent event) {
                switch (event.getLevel().toInt()) {
                    case Level.TRACE_INT -> trace.inc();
                    case Level.DEBUG_INT -> debug.inc();
                    case Level.INFO_INT -> info.inc();
                    case Level.WARN_INT -> warn.inc();
                    case Level.ERROR_INT -> error.inc();
                }
            }
        };
        if (LoggerFactory.getILoggerFactory() instanceof LoggerContext context) {
            prometheusAppender.setContext(context);
            prometheusAppender.start();
            context.getLogger(Logger.ROOT_LOGGER_NAME).addAppender(prometheusAppender);
        }

        //jvm (hotspot) metrics
        JvmMetrics.builder().register();

        //gc pause buckets
        final GcNotificationListener gcNotificationListener = new GcNotificationListener();
        for (GarbageCollectorMXBean gcBean : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (gcBean instanceof NotificationEmitter) {
                ((NotificationEmitter) gcBean).addNotificationListener(gcNotificationListener, null, gcBean);
            }
        }

        log.info("Prometheus metrics set up");
    }
}
