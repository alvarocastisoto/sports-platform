package com.sportsplatform.trainingservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {"training.outbox.scheduling-enabled=false", "training.outbox.backfill-enabled=true"})
class RunKafkaIntegrationTest extends WorkoutBrokerTestSupport {
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-12-10T12:00:00+02:00");
    private static final CreateRun ORIGINAL = new CreateRun(START, 5000, 1800, null);
    private static final CreateRun UPDATED = new CreateRun(START, 5100, 1850, 1600);

    @Autowired RunService runs;
    @Autowired OutboxRelay relay;
    @Autowired OutboxBackfill backfill;
    @Autowired JdbcClient jdbc;
    @Autowired ObjectMapper mapper;

    @Test
    void failedOutboxInsertRollsBackTheRun() {
        jdbc.sql("ALTER TABLE run_outbox ADD CONSTRAINT reject_insert CHECK (false) NOT VALID").update();
        try {
            assertThrows(DataIntegrityViolationException.class, () -> runs.create("rollback", ORIGINAL));
            assertEquals(0, jdbc.sql("SELECT count(*) FROM runs WHERE owner = 'rollback'").query(Integer.class).single());
        } finally {
            jdbc.sql("ALTER TABLE run_outbox DROP CONSTRAINT reject_insert").update();
        }
    }

    @Test
    void publishesOnlyTheVersionedRunFieldsOnTheRunTopic() {
        UUID id = runs.create("subject", ORIGINAL).runId();
        assertTrue(relay.publishNext(OutboxStream.RUN));
        runs.update("subject", id, 1, UPDATED);
        assertTrue(relay.publishNext(OutboxStream.RUN));
        runs.delete("subject", id, 2);
        assertTrue(relay.publishNext(OutboxStream.RUN));
        assertFalse(relay.publishNext(OutboxStream.RUN));

        var values = consume("training.runs.v1", id, 3);
        assertEquals(3, values.size());
        var types = List.of("RunRecorded", "RunUpdated", "RunDeleted");
        for (int revision = 1; revision <= 3; revision++) {
            var event = mapper.readTree(values.get(revision - 1));
            assertEquals(types.get(revision - 1), event.get("eventType").asString());
            assertEquals(id.toString(), event.get("runId").asString());
            assertEquals(revision, event.get("revision").asInt());
            assertEquals(1, event.get("schemaVersion").asInt());
            assertTrue(event.get("occurredAt").asString().endsWith("Z"));
            Instant.parse(event.get("occurredAt").asString());
            assertEquals(jdbc.sql("SELECT event_id FROM run_outbox WHERE run_id = ? AND revision = ?")
                    .params(id, revision).query(UUID.class).single(), UUID.fromString(event.get("eventId").asString()));
            if (revision == 3) {
                assertEquals(6, event.size());
                continue;
            }
            assertEquals("subject", event.get("subjectId").asString());
            assertEquals("2026-12-10T10:00:00Z", event.get("performedAt").asString());
            assertEquals(revision == 1 ? 5000 : 5100, event.get("distanceMeters").asInt());
            assertEquals(revision == 1 ? 1800 : 1850, event.get("elapsedSeconds").asInt());
            assertEquals(revision == 1 ? 10 : 11, event.size());
            if (revision == 1) assertFalse(event.has("movingSeconds"));
            else assertEquals(1600, event.get("movingSeconds").asInt());
        }
    }

    @Test
    @Transactional
    void backfillsOnlyCurrentAndTerminalRevisionsAfterExpiry() {
        UUID active = runs.create("subject", ORIGINAL).runId();
        runs.update("subject", active, 1, UPDATED);
        UUID deleted = runs.create("subject", ORIGINAL).runId();
        runs.delete("subject", deleted, 1);
        var job = new OutboxPublication.PublicationJob(relay, jdbc, OutboxStream.RUN);
        jdbc.sql("UPDATE run_outbox SET published_at = now() - interval '8 days' WHERE run_id IN (?, ?)")
                .params(active, deleted).update();
        job.expirePublished();
        backfill.run(new DefaultApplicationArguments());
        backfill.run(new DefaultApplicationArguments());
        assertEquals(List.of("RunDeleted", "RunUpdated"), jdbc.sql("""
                SELECT payload::jsonb ->> 'eventType' AS type FROM run_outbox
                WHERE run_id IN (?, ?) AND published_at IS NULL ORDER BY type
                """).params(active, deleted).query(String.class).list());
        jdbc.sql("UPDATE run_outbox SET quarantined = true, attempts = 12 WHERE run_id = ?").param(active).update();
        assertEquals("DEGRADED", job.health().getStatus().getCode());
        var workoutJob = new OutboxPublication.PublicationJob(relay, jdbc, OutboxStream.WORKOUT);
        assertEquals("UP", workoutJob.health().getStatus().getCode());
    }
}
