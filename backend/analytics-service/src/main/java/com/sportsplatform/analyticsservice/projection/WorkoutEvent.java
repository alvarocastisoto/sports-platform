package com.sportsplatform.analyticsservice.projection;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record WorkoutEvent(@NotNull UUID eventId, String eventType, int schemaVersion, @NotNull String occurredAt,
                           @NotNull UUID workoutId, @Positive long revision, String subjectId, String performedAt,
                           @Size(min = 1, max = 100) List<@NotNull @Valid Exercise> exercises) {
    public record Exercise(UUID exerciseId, @NotBlank @Size(max = 200) String exerciseName,
                           @NotNull @Size(min = 1, max = 100) List<@NotNull @Valid ExerciseSet> sets) { }

    public record ExerciseSet(@Positive int repetitions,
                              @NotNull @DecimalMin("0") @Digits(integer = 7, fraction = 3) BigDecimal weight,
                              @NotNull @Pattern(regexp = "kg|lb") String weightUnit,
                              @NotNull @Pattern(regexp = "TOTAL|PER_DUMBBELL") String weightMode,
                              @DecimalMin("1") @DecimalMax("10") @Digits(integer = 2, fraction = 1) BigDecimal rpe) { }

    boolean deleted() {
        return "WorkoutDeleted".equals(eventType);
    }
}
