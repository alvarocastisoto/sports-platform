package com.sportsplatform.trainingservice;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
class WorkoutOutbox {
    private static final String INSERT = """
            INSERT INTO workout_outbox(event_id, workout_id, revision, payload)
            VALUES (:eventId, :workoutId, :revision, :payload)
            """;

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;

    WorkoutOutbox(JdbcClient jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    void append(WorkoutEvent event) {
        insert(INSERT, event);
    }

    void backfill(WorkoutEvent event) {
        insert(INSERT + "ON CONFLICT (workout_id, revision) DO NOTHING", event);
    }

    private void insert(String sql, WorkoutEvent event) {
        jdbc.sql(sql)
                .param("eventId", event.eventId())
                .param("workoutId", event.workoutId())
                .param("revision", event.revision())
                .param("payload", mapper.writeValueAsString(event))
                .update();
    }
}

@JsonInclude(JsonInclude.Include.NON_NULL)
record WorkoutEvent(UUID eventId, String eventType, int schemaVersion, Instant occurredAt,
                    UUID workoutId, long revision, String subjectId, Instant performedAt,
                    List<Exercise> exercises) {
    private static final int SCHEMA_VERSION = 1;

    static WorkoutEvent snapshot(String owner, WorkoutDetail workout) {
        String type = workout.revision() == 1 ? "WorkoutRecorded" : "WorkoutUpdated";
        return new WorkoutEvent(UUID.randomUUID(), type, SCHEMA_VERSION, Instant.now(),
                workout.workoutId(), workout.revision(), owner, workout.performedAt().toInstant(),
                workout.exercises().stream().map(Exercise::from).toList());
    }

    static WorkoutEvent deleted(UUID workoutId, long revision) {
        return new WorkoutEvent(UUID.randomUUID(), "WorkoutDeleted", SCHEMA_VERSION, Instant.now(),
                workoutId, revision, null, null, null);
    }

    record Exercise(UUID exerciseId, String exerciseName, List<ExerciseSet> sets) {
        static Exercise from(ExerciseDetail exercise) {
            return new Exercise(exercise.exerciseId(), exercise.exerciseName(),
                    exercise.sets().stream().map(ExerciseSet::from).toList());
        }
    }

    record ExerciseSet(int repetitions, BigDecimal weight, String weightUnit, String weightMode, BigDecimal rpe) {
        static ExerciseSet from(SetDetail set) {
            return new ExerciseSet(set.repetitions(), set.weight(), set.weightUnit().name(),
                    set.weightMode().name(), set.rpe());
        }
    }
}
