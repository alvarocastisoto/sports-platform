package com.sportsplatform.trainingservice;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

record CreateWorkout(@NotNull OffsetDateTime performedAt,
                     @NotEmpty @Size(max = 100) List<@NotNull @Valid ExerciseInput> exercises) { }
record ExerciseInput(UUID exerciseId, @NotBlank @Size(max = 200) String exerciseName,
                     @NotEmpty @Size(max = 100) List<@NotNull @Valid SetInput> sets) { }
record SetInput(@NotNull @Positive Integer repetitions,
                @NotNull @DecimalMin("0") @Digits(integer = 7, fraction = 3) BigDecimal weight,
                @NotNull WeightUnit weightUnit,
                @NotNull WeightMode weightMode,
                @DecimalMin("1") @DecimalMax("10") @Digits(integer = 2, fraction = 1) BigDecimal rpe) { }
enum WeightUnit { kg, lb }
enum WeightMode { TOTAL, PER_DUMBBELL }
record WorkoutPage(List<WorkoutSummary> items, String nextCursor) { }
record WorkoutSummary(UUID workoutId, OffsetDateTime performedAt) { }
record WorkoutDetail(UUID workoutId, @Positive long revision, OffsetDateTime performedAt, List<ExerciseDetail> exercises) { }
record ExerciseDetail(UUID exerciseId, String exerciseName, List<SetDetail> sets) { }
record SetDetail(int repetitions, BigDecimal weight, WeightUnit weightUnit, WeightMode weightMode, BigDecimal rpe) { }
record PreviewTextRequest(@NotNull @Size(max = 20000) String text) { }
record WorkoutPreview(List<ExerciseInput> exercises, List<PreviewIssue> issues,
                      DraftCorrection correction, List<Integer> ambiguousExercises) {
    WorkoutPreview(List<ExerciseInput> exercises, List<PreviewIssue> issues) {
        this(exercises, issues, null, List.of());
    }
}
record PreviewIssue(int line, String message) { }


@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
class WorkoutOpenApiSecurityScheme { }
