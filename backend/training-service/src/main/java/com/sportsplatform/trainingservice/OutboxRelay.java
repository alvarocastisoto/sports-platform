package com.sportsplatform.trainingservice;

import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.common.KafkaException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
class OutboxRelay {
    private static final Logger LOG = LoggerFactory.getLogger(OutboxRelay.class);
    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final MeterRegistry meters;

    OutboxRelay(JdbcClient jdbc, KafkaTemplate<String, String> kafka, MeterRegistry meters) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.meters = meters;
    }

    private record Pending(UUID eventId, UUID aggregateId, String payload, int attempts) {}

    // Only the outbox row is locked during the bounded wait. A rollback after ACK permits redelivery.
    @Transactional
    boolean publishNext(OutboxStream stream) {
        var next = jdbc.sql("""
                SELECT event_id, %s, payload, attempts FROM %s
                WHERE published_at IS NULL AND NOT quarantined AND next_attempt_at <= now()
                ORDER BY next_attempt_at, created_at, event_id
                LIMIT 1 FOR UPDATE SKIP LOCKED
                """.formatted(stream.idColumn, stream.outbox))
                .query((rs, row) -> new Pending(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getString(3), rs.getInt(4))).optional();
        if (next.isEmpty()) return false;
        Pending event = next.get();
        try {
            kafka.send(stream.topic, event.aggregateId().toString(), event.payload()).get(12, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | TimeoutException | KafkaException | org.springframework.kafka.KafkaException failure) {
            retry(stream, event, failure);
            return false;
        }
        jdbc.sql("UPDATE %s SET published_at = clock_timestamp() WHERE event_id = ?".formatted(stream.outbox))
                .param(event.eventId()).update();
        meters.counter(stream.metricPrefix + ".acks").increment();
        return true;
    }

    private void retry(OutboxStream stream, Pending event, Exception failure) {
        int attempt = event.attempts() + 1;
        boolean quarantine = attempt >= 12;
        int delaySeconds = 1 << Math.min(attempt, 9);
        jdbc.sql("""
                UPDATE %s SET attempts = ?, quarantined = ?,
                    next_attempt_at = clock_timestamp() + ? * interval '1 second'
                WHERE event_id = ?
                """.formatted(stream.outbox)).params(attempt, quarantine, delaySeconds, event.eventId()).update();
        meters.counter(stream.metricPrefix + ".failures", "quarantine", Boolean.toString(quarantine)).increment();
        LOG.warn("{} publication failed: attempt={}, quarantine={}, error={}",
                stream, attempt, quarantine, failure.getClass().getSimpleName());
    }
}
