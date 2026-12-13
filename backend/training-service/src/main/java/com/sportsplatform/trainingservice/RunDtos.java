package com.sportsplatform.trainingservice;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

record CreateRun(
        @NotNull @JsonDeserialize(using = RunInstant.class) OffsetDateTime performedAt,
        @NotNull @Positive @JsonDeserialize(using = RunInteger.class) Integer distanceMeters,
        @NotNull @Positive @JsonDeserialize(using = RunInteger.class) Integer elapsedSeconds,
        @Positive @JsonDeserialize(using = RunInteger.class) Integer movingSeconds) {

    @AssertTrue
    private boolean isMovingTimeValid() {
        return movingSeconds == null || elapsedSeconds == null || movingSeconds <= elapsedSeconds;
    }

    static class RunInteger extends ValueDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return context.reportInputMismatch(Integer.class, "Expected integer");
            }
            return parser.getIntValue();
        }
    }

    static class RunInstant extends ValueDeserializer<OffsetDateTime> {
        @Override
        public OffsetDateTime deserialize(JsonParser parser, DeserializationContext context) {
            if (!parser.hasToken(JsonToken.VALUE_STRING)) {
                return context.reportInputMismatch(OffsetDateTime.class, "Expected ISO timestamp with offset");
            }
            try {
                var instant = OffsetDateTime.parse(parser.getString()).withOffsetSameInstant(ZoneOffset.UTC);
                if (instant.getYear() < 1 || instant.getYear() > 9999) {
                    return context.reportInputMismatch(OffsetDateTime.class, "Expected four-digit UTC year");
                }
                return instant;
            } catch (DateTimeException invalid) {
                return context.reportInputMismatch(OffsetDateTime.class, "Invalid ISO timestamp with offset");
            }
        }
    }
}

record RunPage(List<RunDetail> items, String nextCursor) { }

record RunDetail(UUID runId, long revision, OffsetDateTime performedAt, int distanceMeters,
                 int elapsedSeconds, Integer movingSeconds, double elapsedPaceSecondsPerKm,
                 Double movingPaceSecondsPerKm) {

    static RunDetail from(UUID id, long revision, OffsetDateTime performedAt, int meters,
                          int elapsed, Integer moving) {
        return new RunDetail(id, revision, performedAt, meters, elapsed, moving,
                1000.0 * elapsed / meters, moving == null ? null : 1000.0 * moving / meters);
    }
}
