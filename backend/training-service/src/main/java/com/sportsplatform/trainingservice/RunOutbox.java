package com.sportsplatform.trainingservice;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

@Component
class RunOutbox {
    private static final String INSERT = """
            INSERT INTO run_outbox(event_id, run_id, revision, payload)
            VALUES (:eventId, :runId, :revision, :payload)
            """;

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    RunOutbox(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    void append(RunEvent event) {
        insert(INSERT, event);
    }

    void backfill(RunEvent event) {
        insert(INSERT + "ON CONFLICT (run_id, revision) DO NOTHING", event);
    }

    private void insert(String sql, RunEvent event) {
        jdbc.sql(sql)
                .param("eventId", event.eventId())
                .param("runId", event.runId())
                .param("revision", event.revision())
                .param("payload", mapper.writeValueAsString(event))
                .update();
    }
}

@JsonInclude(JsonInclude.Include.NON_NULL)
record RunEvent(UUID eventId, String eventType, int schemaVersion, Instant occurredAt,
                UUID runId, long revision, String subjectId, Instant performedAt,
                Integer distanceMeters, Integer elapsedSeconds, Integer movingSeconds) {
    private static final int SCHEMA_VERSION = 1;

    static RunEvent snapshot(String owner, RunDetail run) {
        String type = run.revision() == 1 ? "RunRecorded" : "RunUpdated";
        return new RunEvent(UUID.randomUUID(), type, SCHEMA_VERSION, Instant.now(),
                run.runId(), run.revision(), owner, run.performedAt().toInstant(),
                run.distanceMeters(), run.elapsedSeconds(), run.movingSeconds());
    }

    static RunEvent deleted(UUID runId, long revision) {
        return new RunEvent(UUID.randomUUID(), "RunDeleted", SCHEMA_VERSION, Instant.now(),
                runId, revision, null, null, null, null, null);
    }
}
