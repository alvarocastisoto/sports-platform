package com.sportsplatform.trainingservice;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.function.BiConsumer;

@Component
@ConditionalOnProperty(name = "training.outbox.backfill-enabled", havingValue = "true")
class OutboxBackfill implements ApplicationRunner {
    private static final int BATCH_SIZE = 100;

    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;
    private final WorkoutService workouts;
    private final WorkoutOutbox workoutOutbox;
    private final RunService runs;
    private final RunOutbox runOutbox;

    OutboxBackfill(JdbcClient jdbc, TransactionTemplate transactions, WorkoutService workouts,
                   WorkoutOutbox workoutOutbox, RunService runs, RunOutbox runOutbox) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.workouts = workouts;
        this.workoutOutbox = workoutOutbox;
        this.runs = runs;
        this.runOutbox = runOutbox;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        backfill(OutboxStream.WORKOUT,
                (owner, id) -> workoutOutbox.backfill(WorkoutEvent.snapshot(owner, workouts.get(owner, id))),
                (id, revision) -> workoutOutbox.backfill(WorkoutEvent.deleted(id, revision)));
        backfill(OutboxStream.RUN,
                (owner, id) -> runOutbox.backfill(RunEvent.snapshot(owner, runs.get(owner, id))),
                (id, revision) -> runOutbox.backfill(RunEvent.deleted(id, revision)));
    }

    private void backfill(OutboxStream stream, BiConsumer<String, UUID> snapshot, BiConsumer<UUID, Long> deletion) {
        UUID cursor = null;
        do {
            UUID after = cursor;
            cursor = transactions.execute(status -> backfillSnapshots(stream, after, snapshot));
        } while (cursor != null);
        do {
            UUID after = cursor;
            cursor = transactions.execute(status -> backfillDeletions(stream, after, deletion));
        } while (cursor != null);
    }

    private UUID backfillSnapshots(OutboxStream stream, UUID after, BiConsumer<String, UUID> snapshot) {
        record OwnedActivity(UUID id, String owner) { }
        // Every edit or deletion locks the parent before changing the activity.
        var batch = jdbc.sql("""
                        SELECT id, owner FROM %s a
                        WHERE (CAST(:after AS UUID) IS NULL OR id > :after)
                          AND NOT EXISTS (
                              SELECT 1 FROM %s o WHERE o.%s = a.id AND o.revision = a.revision
                          )
                        ORDER BY id LIMIT :limit FOR SHARE
                        """.formatted(stream.aggregates, stream.outbox, stream.idColumn))
                .param("after", after).param("limit", BATCH_SIZE)
                .query((rs, row) -> new OwnedActivity(rs.getObject("id", UUID.class), rs.getString("owner")))
                .list();
        batch.forEach(activity -> snapshot.accept(activity.owner(), activity.id()));
        return batch.isEmpty() ? null : batch.getLast().id();
    }

    private UUID backfillDeletions(OutboxStream stream, UUID after, BiConsumer<UUID, Long> deletion) {
        record Deletion(UUID id, long revision) { }
        var batch = jdbc.sql("""
                        SELECT %1$s, revision FROM %2$s d
                        WHERE (CAST(:after AS UUID) IS NULL OR %1$s > :after)
                          AND NOT EXISTS (
                              SELECT 1 FROM %3$s o WHERE o.%1$s = d.%1$s AND o.revision = d.revision
                          )
                        ORDER BY %1$s LIMIT :limit
                        """.formatted(stream.idColumn, stream.deletions, stream.outbox))
                .param("after", after).param("limit", BATCH_SIZE)
                .query((rs, row) -> new Deletion(rs.getObject(stream.idColumn, UUID.class), rs.getLong("revision")))
                .list();
        batch.forEach(item -> deletion.accept(item.id(), item.revision()));
        return batch.isEmpty() ? null : batch.getLast().id();
    }
}
