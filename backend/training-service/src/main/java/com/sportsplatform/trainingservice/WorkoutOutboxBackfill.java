package com.sportsplatform.trainingservice;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

@Component
@ConditionalOnProperty(name = "training.outbox.backfill-enabled", havingValue = "true")
class WorkoutOutboxBackfill implements ApplicationRunner {
    private static final int BATCH_SIZE = 100;

    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;
    private final WorkoutService workouts;
    private final WorkoutOutbox outbox;

    WorkoutOutboxBackfill(JdbcClient jdbc, TransactionTemplate transactions,
                          WorkoutService workouts, WorkoutOutbox outbox) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.workouts = workouts;
        this.outbox = outbox;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        UUID cursor = null;
        do {
            UUID after = cursor;
            cursor = transactions.execute(status -> backfillWorkouts(after));
        } while (cursor != null);
        do {
            UUID after = cursor;
            cursor = transactions.execute(status -> backfillDeletions(after));
        } while (cursor != null);
    }

    private UUID backfillWorkouts(UUID after) {
        record WorkoutOwner(UUID id, String owner) { }
        // Every edit or deletion locks the parent before changing the exercises and sets.
        var batch = jdbc.sql("""
                        SELECT id, owner FROM workouts w
                        WHERE (CAST(:after AS UUID) IS NULL OR id > :after)
                          AND NOT EXISTS (
                              SELECT 1 FROM workout_outbox o WHERE o.workout_id = w.id AND o.revision = w.revision
                          )
                        ORDER BY id LIMIT :limit FOR SHARE
                        """)
                .param("after", after).param("limit", BATCH_SIZE)
                .query((rs, row) -> new WorkoutOwner(rs.getObject("id", UUID.class), rs.getString("owner")))
                .list();
        for (var workout : batch) {
            var detail = workouts.get(workout.owner(), workout.id());
            outbox.backfill(WorkoutEvent.snapshot(workout.owner(), detail));
        }
        return batch.isEmpty() ? null : batch.getLast().id();
    }

    private UUID backfillDeletions(UUID after) {
        var batch = jdbc.sql("""
                        SELECT workout_id, revision FROM workout_deletions d
                        WHERE (CAST(:after AS UUID) IS NULL OR workout_id > :after)
                          AND NOT EXISTS (
                              SELECT 1 FROM workout_outbox o WHERE o.workout_id = d.workout_id AND o.revision = d.revision
                          )
                        ORDER BY workout_id LIMIT :limit
                        """)
                .param("after", after).param("limit", BATCH_SIZE)
                .query((rs, row) -> WorkoutEvent.deleted(rs.getObject("workout_id", UUID.class), rs.getLong("revision")))
                .list();
        batch.forEach(outbox::backfill);
        return batch.isEmpty() ? null : batch.getLast().workoutId();
    }
}
