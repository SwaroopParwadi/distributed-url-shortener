package com.urlshortener.analytics;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class ClickRecorder {

    private static final Logger log =
            LoggerFactory.getLogger(ClickRecorder.class);

    private final JdbcTemplate jdbc;
    private final ThreadPoolExecutor writer;
    private final long shutdownWaitSeconds;

    private final Counter persistedCounter;
    private final Counter failedCounter;
    private final Counter droppedCounter;

    private final AtomicBoolean accepting =
            new AtomicBoolean(true);

    private final AtomicBoolean queueWarningLogged =
            new AtomicBoolean(false);

    public ClickRecorder(
            JdbcTemplate jdbc,
            MeterRegistry meterRegistry,
            @Value("${app.analytics.queue-capacity:4096}")
            int queueCapacity,
            @Value("${app.analytics.shutdown-wait-seconds:10}")
            long shutdownWaitSeconds) {

        if (queueCapacity < 1) {
            throw new IllegalArgumentException(
                    "Analytics queue capacity must be positive"
            );
        }

        if (shutdownWaitSeconds < 1) {
            throw new IllegalArgumentException(
                    "Analytics shutdown wait must be positive"
            );
        }

        this.jdbc = jdbc;
        this.shutdownWaitSeconds = shutdownWaitSeconds;

        this.writer = new ThreadPoolExecutor(
                1,
                1,
                0,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(queueCapacity),
                Thread.ofPlatform()
                        .daemon()
                        .name("click-event-writer")
                        .factory(),
                new ThreadPoolExecutor.AbortPolicy()
        );

        this.persistedCounter = Counter
                .builder("click.events.persisted")
                .description(
                        "Click events successfully stored in PostgreSQL"
                )
                .register(meterRegistry);

        this.failedCounter = Counter
                .builder("click.events.failed")
                .description(
                        "Click events that failed during database writing"
                )
                .register(meterRegistry);

        this.droppedCounter = Counter
                .builder("click.events.dropped")
                .description(
                        "Click events rejected because the queue was unavailable"
                )
                .register(meterRegistry);

        Gauge.builder(
                        "click.events.queue.depth",
                        writer,
                        executor -> executor.getQueue().size()
                )
                .description(
                        "Number of click events waiting to be written"
                )
                .register(meterRegistry);
    }

    public void record(long linkId) {

        if (!accepting.get()) {
            droppedCounter.increment();
            return;
        }

        OffsetDateTime clickedAt =
                OffsetDateTime.now(ZoneOffset.UTC);

        UUID requestId = UUID.randomUUID();

        try {
            writer.execute(
                    () -> persist(
                            linkId,
                            clickedAt,
                            requestId
                    )
            );
        } catch (RejectedExecutionException exception) {
            droppedCounter.increment();

            if (queueWarningLogged.compareAndSet(
                    false,
                    true
            )) {
                log.warn(
                        "Click analytics queue is full; " +
                        "some click events are being dropped"
                );
            }
        }
    }

    private void persist(
            long linkId,
            OffsetDateTime clickedAt,
            UUID requestId) {

        try {
            int inserted = jdbc.update("""
                    INSERT INTO click_events (
                        short_link_id,
                        clicked_at,
                        request_id
                    )
                    SELECT id, ?, ?
                    FROM short_links
                    WHERE id = ?
                    ON CONFLICT (request_id) DO NOTHING
                    """,
                    clickedAt,
                    requestId,
                    linkId
            );

            if (inserted == 1) {
                persistedCounter.increment();
            } else {
                droppedCounter.increment();
            }

        } catch (DataAccessException exception) {
            failedCounter.increment();

            log.debug(
                    "Click event write failed ({})",
                    exception.getClass().getSimpleName()
            );
        }
    }

    @PreDestroy
    void stop() {

        accepting.set(false);
        writer.shutdown();

        try {
            boolean finished = writer.awaitTermination(
                    shutdownWaitSeconds,
                    TimeUnit.SECONDS
            );

            if (!finished) {
                List<Runnable> abandonedTasks =
                        writer.shutdownNow();

                droppedCounter.increment(
                        abandonedTasks.size()
                );

                log.warn(
                        "Click analytics shutdown timed out; " +
                        "{} queued events were abandoned",
                        abandonedTasks.size()
                );
            }

        } catch (InterruptedException exception) {
            List<Runnable> abandonedTasks =
                    writer.shutdownNow();

            droppedCounter.increment(
                    abandonedTasks.size()
            );

            Thread.currentThread().interrupt();

            log.warn(
                    "Click analytics shutdown was interrupted"
            );
        }
    }
}