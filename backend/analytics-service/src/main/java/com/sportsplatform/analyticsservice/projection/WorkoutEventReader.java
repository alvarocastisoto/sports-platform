package com.sportsplatform.analyticsservice.projection;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Optional;

import jakarta.validation.Validator;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

@Component
class WorkoutEventReader {
    // PostgreSQL timestamptz, including the upper bound after rounding to microseconds.
    private static final Instant FIRST_TIMESTAMP = Instant.parse("-4713-11-24T00:00:00Z");
    private static final Instant LAST_TIMESTAMP = Instant.parse("+294276-12-31T23:59:59.999999499Z");
    private final Validator validator;
    private final JsonMapper mapper = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .withCoercionConfig(LogicalType.Textual, config -> config
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
            .build();

    WorkoutEventReader(Validator validator) {
        this.validator = validator;
    }

    Optional<WorkoutEvent> read(String key, byte[] payload) {
        if (key == null || payload == null) {
            return Optional.empty();
        }
        try {
            WorkoutEvent event = mapper.readValue(payload, WorkoutEvent.class);
            if (event == null || event.schemaVersion() != 1 || !validator.validate(event).isEmpty()
                    || !event.workoutId().toString().equalsIgnoreCase(key) || !validSnapshot(event)) {
                return Optional.empty();
            }
            Instant.parse(event.occurredAt());
            return Optional.of(event);
        } catch (JacksonException | DateTimeParseException invalid) {
            return Optional.empty();
        }
    }

    private boolean validSnapshot(WorkoutEvent event) {
        if (event.deleted()) {
            return event.revision() > 1 && event.subjectId() == null
                    && event.performedAt() == null && event.exercises() == null;
        }
        String expectedType = event.revision() == 1 ? "WorkoutRecorded" : "WorkoutUpdated";
        if (!expectedType.equals(event.eventType()) || event.subjectId() == null || event.subjectId().isBlank()
                || event.subjectId().contains("\0") || event.performedAt() == null || event.exercises() == null) {
            return false;
        }
        Instant performed = Instant.parse(event.performedAt());
        if (performed.isBefore(FIRST_TIMESTAMP) || performed.isAfter(LAST_TIMESTAMP)) {
            return false;
        }
        return event.exercises().stream().noneMatch(exercise -> exercise.exerciseName().contains("\0"));
    }
}
