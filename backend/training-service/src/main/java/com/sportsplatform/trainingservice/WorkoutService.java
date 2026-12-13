package com.sportsplatform.trainingservice;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
class WorkoutService {
    private static final String WORKOUT_COLUMNS = "SELECT id, performed_at FROM workouts ";
    private static final RowMapper<WorkoutSummary> SUMMARY_MAPPER = (rs, row) ->
            new WorkoutSummary(rs.getObject("id", UUID.class), rs.getObject("performed_at", OffsetDateTime.class));

    private final JdbcClient jdbc;
    private final ExerciseCatalog catalog;
    private final WorkoutOutbox outbox;

    WorkoutService(JdbcClient jdbc, ExerciseCatalog catalog, WorkoutOutbox outbox) {
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    WorkoutPreview resolvePreview(String owner, WorkoutPreview preview) {
        List<Integer> ambiguous = new ArrayList<>();
        List<ExerciseInput> resolved = new ArrayList<>();
        for (ExerciseInput exercise : preview.exercises()) {
            UUID id = previewId(owner, exercise.exerciseName(), resolved.size() + 1, ambiguous);
            resolved.add(new ExerciseInput(id, exercise.exerciseName(), exercise.sets()));
        }
        DraftCorrection correction = preview.correction();
        if (correction != null && correction.exerciseName() != null) {
            correction = correction.withId(previewId(owner, correction.exerciseName(),
                    correction.exerciseNumber(), ambiguous));
        }
        return new WorkoutPreview(resolved, preview.issues(), correction, ambiguous);
    }

    private UUID previewId(String owner, String name, int number, List<Integer> ambiguous) {
        List<UUID> matches = catalog.exactMatches(owner, name);
        if (matches.size() > 1) ambiguous.add(number);
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    @Transactional
    WorkoutDetail create(String owner, CreateWorkout request) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO workouts(id, owner, performed_at) VALUES (:id, :owner, :at)")
                .param("id", id)
                .param("owner", owner)
                .param("at", request.performedAt())
                .update();

        return saveExercises(owner, id, request, List.of());
    }

    @Transactional
    WorkoutDetail update(String owner, UUID id, long revision, CreateWorkout request) {
        int changed = jdbc.sql("""
                        UPDATE workouts SET performed_at = :at, revision = revision + 1
                        WHERE id = :id AND owner = :owner AND revision = :revision
                        """)
                .param("id", id).param("owner", owner).param("revision", revision)
                .param("at", request.performedAt()).update();
        if (changed == 0) throw writeFailure(owner, id);

        List<ExerciseLink> previous = jdbc.sql("""
                        DELETE FROM workout_exercises WHERE workout_id = :id
                        RETURNING exercise_id, exercise_name
                        """)
                .param("id", id)
                .query((rs, row) -> new ExerciseLink(rs.getObject("exercise_id", UUID.class),
                        rs.getString("exercise_name")))
                .list();
        return saveExercises(owner, id, request, previous);
    }

    @Transactional
    void delete(String owner, UUID id, long revision) {
        int deleted = jdbc.sql("""
                        WITH removed AS (
                            DELETE FROM workouts
                            WHERE id = :id AND owner = :owner AND revision = :revision
                            RETURNING id, revision
                        )
                        INSERT INTO workout_deletions(workout_id, revision)
                        SELECT id, revision + 1 FROM removed
                        """)
                .param("id", id).param("owner", owner).param("revision", revision).update();
        if (deleted == 0) throw writeFailure(owner, id);
        outbox.append(WorkoutEvent.deleted(id, revision + 1));
    }

    private ResponseStatusException writeFailure(String owner, UUID id) {
        boolean owned = jdbc.sql("SELECT EXISTS (SELECT 1 FROM workouts WHERE id = :id AND owner = :owner)")
                .param("id", id).param("owner", owner).query(Boolean.class).single();
        if (!owned) return new ResponseStatusException(HttpStatus.NOT_FOUND);
        return new ResponseStatusException(HttpStatus.CONFLICT, "WORKOUT_REVISION_CONFLICT");
    }

    private record ExerciseLink(UUID exerciseId, String name) { }

    private WorkoutDetail saveExercises(String owner, UUID id, CreateWorkout request, List<ExerciseLink> previous) {
        var remaining = new ArrayList<>(previous);
        for (int exercisePosition = 0; exercisePosition < request.exercises().size(); exercisePosition++) {
            ExerciseInput exercise = request.exercises().get(exercisePosition);
            // Consume each historical link once so duplicates still require catalog validation.
            boolean preserved = remaining.remove(new ExerciseLink(exercise.exerciseId(), exercise.exerciseName()));
            UUID exerciseId = preserved ? exercise.exerciseId() : catalog.resolve(owner, exercise);
            insertExercise(id, exercisePosition, exercise, exerciseId);
            for (int setPosition = 0; setPosition < exercise.sets().size(); setPosition++) {
                insertSet(id, exercisePosition, setPosition, exercise.sets().get(setPosition));
            }
        }
        WorkoutDetail saved = get(owner, id);
        outbox.append(WorkoutEvent.snapshot(owner, saved));
        return saved;
    }

    @Transactional(readOnly = true)
    WorkoutPage list(String owner, int limit, String cursor) {
        UUID anchor = cursor == null ? null : resolveCursor(owner, cursor);
        List<WorkoutSummary> rows = fetchPage(owner, anchor, limit + 1);
        boolean hasNext = rows.size() > limit;
        if (hasNext) {
            rows = new ArrayList<>(rows.subList(0, limit));
        }
        String nextCursor = hasNext ? encodeCursor(rows.getLast().workoutId()) : null;
        return new WorkoutPage(rows, nextCursor);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    WorkoutDetail get(String owner, UUID id) {
        record Header(long revision, OffsetDateTime performedAt) { }
        Header workout = jdbc.sql("SELECT revision, performed_at FROM workouts WHERE id = :id AND owner = :owner")
                .param("id", id)
                .param("owner", owner)
                .query((rs, row) -> new Header(rs.getLong("revision"), rs.getObject("performed_at", OffsetDateTime.class)))
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        List<ExerciseDetail> exercises = jdbc.sql("""
                        SELECT position, exercise_id, exercise_name
                        FROM workout_exercises
                        WHERE workout_id = :id
                        ORDER BY position
                        """)
                .param("id", id)
                .query((rs, row) -> new ExerciseDetail(
                        rs.getObject("exercise_id", UUID.class), rs.getString("exercise_name"),
                        findSets(id, rs.getInt("position"))))
                .list();

        return new WorkoutDetail(id, workout.revision(), workout.performedAt(), exercises);
    }

    private void insertExercise(UUID workoutId, int position, ExerciseInput exercise, UUID exerciseId) {
        jdbc.sql("""
                        INSERT INTO workout_exercises(workout_id, position, exercise_name, exercise_id)
                        VALUES (:id, :position, :name, :exerciseId)
                        """)
                .param("id", workoutId)
                .param("position", position)
                .param("name", exercise.exerciseName())
                .param("exerciseId", exerciseId)
                .update();
    }

    private void insertSet(UUID workoutId, int exercisePosition, int setPosition, SetInput set) {
        if (set.weight().scale() > 3 || set.weight().precision() > 10
                || (set.rpe() != null && set.rpe().scale() > 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        jdbc.sql("""
                        INSERT INTO workout_sets(
                            workout_id, exercise_position, position, repetitions,
                            weight, weight_unit, weight_mode, rpe
                        ) VALUES (
                            :id, :exercise, :position, :repetitions,
                            :weight, :unit, :mode, :rpe
                        )
                        """)
                .param("id", workoutId)
                .param("exercise", exercisePosition)
                .param("position", setPosition)
                .param("repetitions", set.repetitions())
                .param("weight", set.weight())
                .param("unit", set.weightUnit().name())
                .param("mode", set.weightMode().name())
                .param("rpe", set.rpe())
                .update();
    }

    private UUID resolveCursor(String owner, String cursor) {
        UUID anchor;
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            anchor = UUID.fromString(decoded);
            if (!anchor.toString().equals(decoded)) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }

        Long owned = jdbc.sql("SELECT COUNT(*) FROM workouts WHERE id = :id AND owner = :owner")
                .param("id", anchor)
                .param("owner", owner)
                .query(Long.class)
                .single();
        if (owned == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return anchor;
    }

    private List<WorkoutSummary> fetchPage(String owner, UUID anchor, int resultLimit) {
        if (anchor == null) {
            return jdbc.sql(WORKOUT_COLUMNS + """
                            WHERE owner = :owner
                            ORDER BY performed_at DESC, id DESC
                            LIMIT :limit
                            """)
                    .param("owner", owner)
                    .param("limit", resultLimit)
                    .query(SUMMARY_MAPPER)
                    .list();
        }
        return jdbc.sql(WORKOUT_COLUMNS + """
                        WHERE owner = :owner
                          AND (performed_at, id) < (
                              SELECT performed_at, id FROM workouts WHERE id = :anchor AND owner = :owner
                          )
                        ORDER BY performed_at DESC, id DESC
                        LIMIT :limit
                        """)
                .param("owner", owner)
                .param("anchor", anchor)
                .param("limit", resultLimit)
                .query(SUMMARY_MAPPER)
                .list();
    }

    private String encodeCursor(UUID workoutId) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(workoutId.toString().getBytes(StandardCharsets.UTF_8));
    }

    private List<SetDetail> findSets(UUID workoutId, int exercisePosition) {
        return jdbc.sql("""
                        SELECT repetitions, weight, weight_unit, weight_mode, rpe
                        FROM workout_sets
                        WHERE workout_id = :id AND exercise_position = :exercise
                        ORDER BY position
                        """)
                .param("id", workoutId)
                .param("exercise", exercisePosition)
                .query((rs, row) -> new SetDetail(
                        rs.getInt("repetitions"),
                        rs.getBigDecimal("weight"),
                        WeightUnit.valueOf(rs.getString("weight_unit")),
                        WeightMode.valueOf(rs.getString("weight_mode")),
                        rs.getBigDecimal("rpe")))
                .list();
    }
}
