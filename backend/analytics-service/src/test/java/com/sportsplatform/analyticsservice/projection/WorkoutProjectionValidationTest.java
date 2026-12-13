package com.sportsplatform.analyticsservice.projection;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkoutProjectionValidationTest {
    private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();
    private static final String KEY = UUID.randomUUID().toString();
    private static final String VALID = """
            {"workoutId":"%s","eventId":"%s","revision":1,"eventType":"WorkoutRecorded","schemaVersion":1,
             "occurredAt":"2026-12-01T10:00:00Z","performedAt":"2026-12-01T09:00:00Z","subjectId":"subject-a",
             "exercises":[{"exerciseId":null,"exerciseName":"A","ignored":true,"sets":[
               {"repetitions":2,"weight":12.345,"weightUnit":"lb","weightMode":"TOTAL","rpe":9.5,"ignored":1}
             ]}],"ignored":true}
            """.formatted(KEY, UUID.randomUUID());

    private final WorkoutEventReader reader = new WorkoutEventReader(VALIDATORS.getValidator());

    @AfterAll
    static void closeFactory() {
        VALIDATORS.close();
    }

    @Test
    void acceptsOptionalFieldsAndRejectsMismatchedKeysAndKafkaTombstones() {
        byte[] payload = VALID.getBytes(StandardCharsets.UTF_8);
        assertTrue(reader.read(KEY, payload).isPresent());
        assertTrue(reader.read(null, payload).isEmpty());
        assertTrue(reader.read(UUID.randomUUID().toString(), payload).isEmpty());
        assertTrue(reader.read(KEY, null).isEmpty());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            "schemaVersion":1 | "schemaVersion":2
            "revision":1 | "revision":1.5
            "revision":1 | "revision":2
            WorkoutRecorded | WorkoutUpdated
            WorkoutRecorded | WorkoutDeleted
            WorkoutRecorded | WorkoutUnknown
            "subject-a" | "  "
            "subject-a" | 111
            "2026-12-01T10:00:00Z" | 112
            "2026-12-01T09:00:00Z" | "invalid"
            "2026-12-01T09:00:00Z" | "+294277-01-01T00:00:00Z"
            "2026-12-01T09:00:00Z" | "-5000-01-01T00:00:00Z"
            "exerciseId":null | "exerciseId":"invalid"
            "A" | " "
            "repetitions":2 | "repetitions":0
            "repetitions":2 | "repetitions":"2"
            12.345 | -1
            12.345 | 12.3456
            12.345 | "10"
            12.345 | 10000000
            9.5 | 10.1
            9.5 | 0.9
            9.5 | 9.99
            lb | pounds
            TOTAL | unknown
            """)
    void rejectsMalformedFacts(String part, String replacement) {
        String invalid = VALID.replace(part, replacement);
        assertTrue(reader.read(KEY, invalid.getBytes(StandardCharsets.UTF_8)).isEmpty());
    }
}
