package com.sportsplatform.analyticsservice.projection;

import java.time.Instant;
import java.time.ZoneOffset;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
class WorkoutProjection {
    private static final String UPSERT = """
            INSERT INTO analytics_workouts AS current_workout
                (workout_id, revision, deleted, subject_id, performed_at, exercises)
            VALUES (:workout, :revision, :deleted, :subject, :performed, CAST(:exercises AS jsonb))
            ON CONFLICT (workout_id) DO UPDATE SET
                revision = excluded.revision,
                deleted = excluded.deleted,
                subject_id = excluded.subject_id,
                performed_at = excluded.performed_at,
                exercises = excluded.exercises
            WHERE NOT current_workout.deleted AND excluded.revision > current_workout.revision
                AND (excluded.deleted OR current_workout.subject_id = excluded.subject_id)
            """;

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;
    private final WorkoutEventReader reader;

    WorkoutProjection(JdbcClient jdbc, ObjectMapper mapper, WorkoutEventReader reader) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.reader = reader;
    }

    @Transactional
    public void consume(ConsumerRecord<String, byte[]> record) {
        reader.read(record.key(), record.value()).ifPresentOrElse(
                event -> apply(record, event), () -> quarantine(record, "INVALID_EVENT"));
    }

    private void apply(ConsumerRecord<String, byte[]> record, WorkoutEvent event) {
        int inserted = jdbc.sql("INSERT INTO analytics_inbox(event_id) VALUES (?) ON CONFLICT DO NOTHING")
                .param(event.eventId()).update();
        if (inserted == 0) {
            return;
        }
        int changed = jdbc.sql(UPSERT)
                .param("workout", event.workoutId())
                .param("revision", event.revision())
                .param("deleted", event.deleted())
                .param("subject", event.subjectId())
                .param("performed", event.deleted() ? null : Instant.parse(event.performedAt()).atOffset(ZoneOffset.UTC))
                .param("exercises", event.deleted() ? null : mapper.writeValueAsString(event.exercises()))
                .update();
        // El UPSERT mantiene bloqueada la fila hasta el commit, incluso si se descartó la revisión.
        if (changed == 0 && !event.deleted() && hasDifferentOwner(event)) {
            quarantine(record, "OWNER_MISMATCH");
        }
    }

    private boolean hasDifferentOwner(WorkoutEvent event) {
        return jdbc.sql("SELECT NOT deleted AND subject_id <> ? FROM analytics_workouts WHERE workout_id = ?")
                .params(event.subjectId(), event.workoutId()).query(Boolean.class).single();
    }

    private void quarantine(ConsumerRecord<String, byte[]> record, String code) {
        jdbc.sql("""
                INSERT INTO analytics_quarantine(topic, partition_id, record_offset, code)
                VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                """).params(record.topic(), record.partition(), record.offset(), code).update();
    }
}
