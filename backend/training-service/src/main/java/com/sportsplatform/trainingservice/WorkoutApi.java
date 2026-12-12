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
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import javax.sql.DataSource;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.config.Customizer;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/v1/workouts")
@SecurityRequirement(name = "bearerAuth")
class WorkoutController {
    private final WorkoutService service;

    WorkoutController(WorkoutService service) { this.service = service; }

    @PostMapping
    ResponseEntity<WorkoutDetail> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateWorkout request) {
        WorkoutDetail created = service.create(jwt.getSubject(), request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(created.workoutId()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    WorkoutPage list(@AuthenticationPrincipal Jwt jwt,
                     @RequestParam(defaultValue = "20") int limit,
                     @RequestParam(required = false) String cursor) {
        if (limit < 1 || limit > 100) throw badRequest();
        return service.list(jwt.getSubject(), limit, cursor);
    }

    @GetMapping("/{workoutId}")
    WorkoutDetail get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID workoutId) {
        return service.get(jwt.getSubject(), workoutId);
    }

    private static ResponseStatusException badRequest() { return new ResponseStatusException(HttpStatus.BAD_REQUEST); }
}

@Configuration
class WorkoutJdbcConfiguration {
    @Bean
    JdbcClient workoutJdbcClient(DataSource dataSource) { return JdbcClient.create(dataSource); }
}

@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
class WorkoutOpenApiSecurityScheme { }

record CreateWorkout(@NotNull OffsetDateTime performedAt,
                     @NotEmpty @Size(max = 100) List<@NotNull @Valid ExerciseInput> exercises) { }
record ExerciseInput(@NotBlank @Size(max = 200) String exerciseName,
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
record WorkoutDetail(UUID workoutId, OffsetDateTime performedAt, List<ExerciseDetail> exercises) { }
record ExerciseDetail(String exerciseName, List<SetDetail> sets) { }
record SetDetail(int repetitions, BigDecimal weight, WeightUnit weightUnit, WeightMode weightMode, BigDecimal rpe) { }

@org.springframework.stereotype.Service
class WorkoutService {
    private final JdbcClient jdbc;
    WorkoutService(JdbcClient jdbc) { this.jdbc = jdbc; }

    @Transactional
    WorkoutDetail create(String owner, CreateWorkout request) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO workouts(id, owner, performed_at) VALUES (:id,:owner,:at)")
                .param("id", id).param("owner", owner).param("at", request.performedAt()).update();
        for (int i = 0; i < request.exercises().size(); i++) {
            ExerciseInput exercise = request.exercises().get(i);
            jdbc.sql("INSERT INTO workout_exercises(workout_id, position, exercise_name) VALUES (:id,:position,:name)")
                    .param("id", id).param("position", i).param("name", exercise.exerciseName()).update();
            for (int j = 0; j < exercise.sets().size(); j++) {
                SetInput set = exercise.sets().get(j);
                if (set.weight().scale() > 3 || set.weight().precision() > 10 || (set.rpe() != null && set.rpe().scale() > 1))
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
                jdbc.sql("INSERT INTO workout_sets(workout_id, exercise_position, position, repetitions, weight, weight_unit, weight_mode, rpe) VALUES (:id,:exercise,:position,:reps,:weight,:unit,:mode,:rpe)")
                        .param("id", id).param("exercise", i).param("position", j).param("reps", set.repetitions())
                        .param("weight", set.weight()).param("unit", set.weightUnit().name()).param("mode", set.weightMode().name())
                        .param("rpe", set.rpe()).update();
            }
        }
        return get(owner, id);
    }

    @Transactional(readOnly = true)
    WorkoutPage list(String owner, int limit, String cursor) {
        UUID anchor = null;
        if (cursor != null) {
            String decoded;
            try {
                decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
                anchor = UUID.fromString(decoded);
                if (!anchor.toString().equals(decoded)) throw new IllegalArgumentException();
            } catch (IllegalArgumentException exception) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST); }
            Long owned = jdbc.sql("SELECT COUNT(*) FROM workouts WHERE id=:id AND owner=:owner")
                    .param("id", anchor).param("owner", owner).query(Long.class).single();
            if (owned == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        List<WorkoutSummary> rows = anchor == null
                ? jdbc.sql("SELECT id, performed_at FROM workouts WHERE owner=:owner ORDER BY performed_at DESC,id DESC LIMIT :limit").param("owner", owner).param("limit", limit + 1).query((rs, n) -> new WorkoutSummary(rs.getObject("id", UUID.class), rs.getObject("performed_at", OffsetDateTime.class))).list()
                : jdbc.sql("SELECT id, performed_at FROM workouts WHERE owner=:owner AND (performed_at,id)<(SELECT performed_at,id FROM workouts WHERE id=:anchor AND owner=:owner) ORDER BY performed_at DESC,id DESC LIMIT :limit").param("owner", owner).param("anchor", anchor).param("limit", limit + 1).query((rs, n) -> new WorkoutSummary(rs.getObject("id", UUID.class), rs.getObject("performed_at", OffsetDateTime.class))).list();
        boolean more = rows.size() > limit;
        if (more) rows = new ArrayList<>(rows.subList(0, limit));
        String next = more ? Base64.getUrlEncoder().withoutPadding().encodeToString(rows.getLast().workoutId().toString().getBytes(StandardCharsets.UTF_8)) : null;
        return new WorkoutPage(rows, next);
    }

    @Transactional(readOnly = true)
    WorkoutDetail get(String owner, UUID id) {
        List<WorkoutSummary> found = jdbc.sql("SELECT id, performed_at FROM workouts WHERE id=:id AND owner=:owner")
                .param("id", id).param("owner", owner).query((rs, n) -> new WorkoutSummary(rs.getObject("id", UUID.class), rs.getObject("performed_at", OffsetDateTime.class))).list();
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        List<ExerciseDetail> exercises = jdbc.sql("SELECT position, exercise_name FROM workout_exercises WHERE workout_id=:id ORDER BY position")
                .param("id", id).query((rs, n) -> new ExerciseDetail(rs.getString("exercise_name"), jdbc.sql("SELECT repetitions,weight,weight_unit,weight_mode,rpe FROM workout_sets WHERE workout_id=:id AND exercise_position=:exercise ORDER BY position").param("id", id).param("exercise", rs.getInt("position")).query((setRs, row) -> new SetDetail(setRs.getInt("repetitions"), setRs.getBigDecimal("weight"), WeightUnit.valueOf(setRs.getString("weight_unit")), WeightMode.valueOf(setRs.getString("weight_mode")), setRs.getBigDecimal("rpe"))).list())).list();
        WorkoutSummary workout = found.getFirst();
        return new WorkoutDetail(workout.workoutId(), workout.performedAt(), exercises);
    }
}

@RestControllerAdvice
class WorkoutProblemHandler {
    @ExceptionHandler({ResponseStatusException.class, MethodArgumentNotValidException.class,
            HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ProblemDetail handle(Exception exception) {
        HttpStatus status = exception instanceof ResponseStatusException response ? HttpStatus.valueOf(response.getStatusCode().value()) : HttpStatus.BAD_REQUEST;
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setType(URI.create("about:blank"));
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", status == HttpStatus.NOT_FOUND ? "WORKOUT_NOT_FOUND" : "INVALID_REQUEST");
        return problem;
    }
}
