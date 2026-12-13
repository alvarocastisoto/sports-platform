package com.sportsplatform.trainingservice;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.UUID;

@Service
class RunService {
    private static final String COLUMNS = "id, revision, performed_at, distance_meters, elapsed_seconds, moving_seconds";
    private static final RowMapper<RunDetail> DETAIL = (rs, row) -> RunDetail.from(
            rs.getObject("id", UUID.class), rs.getLong("revision"),
            rs.getObject("performed_at", OffsetDateTime.class), rs.getInt("distance_meters"),
            rs.getInt("elapsed_seconds"), rs.getObject("moving_seconds", Integer.class));

    private final JdbcClient jdbc;
    private final RunOutbox outbox;

    RunService(JdbcClient jdbc, RunOutbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Transactional
    RunDetail create(String owner, CreateRun request) {
        var saved = jdbc.sql("""
                INSERT INTO runs(id, owner, performed_at, distance_meters, elapsed_seconds, moving_seconds)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING
                """ + COLUMNS)
                .params(UUID.randomUUID(), owner, request.performedAt(), request.distanceMeters(),
                        request.elapsedSeconds(), request.movingSeconds()).query(DETAIL).single();
        outbox.append(RunEvent.snapshot(owner, saved));
        return saved;
    }

    @Transactional
    RunDetail update(String owner, UUID id, long revision, CreateRun request) {
        lockRevision(owner, id, revision);
        var saved = jdbc.sql("""
                UPDATE runs SET performed_at = ?, distance_meters = ?, elapsed_seconds = ?,
                                moving_seconds = ?, revision = revision + 1
                WHERE owner = ? AND id = ? RETURNING
                """ + COLUMNS)
                .params(request.performedAt(), request.distanceMeters(), request.elapsedSeconds(),
                        request.movingSeconds(), owner, id).query(DETAIL).single();
        outbox.append(RunEvent.snapshot(owner, saved));
        return saved;
    }

    @Transactional
    void delete(String owner, UUID id, long revision) {
        lockRevision(owner, id, revision);
        jdbc.sql("DELETE FROM runs WHERE owner = ? AND id = ?").params(owner, id).update();
        jdbc.sql("INSERT INTO run_deletions(run_id, revision) VALUES (?, ?)").params(id, revision + 1).update();
        outbox.append(RunEvent.deleted(id, revision + 1));
    }

    private void lockRevision(String owner, UUID id, long revision) {
        if (revision < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        long current = jdbc.sql("SELECT revision FROM runs WHERE owner = ? AND id = ? FOR UPDATE")
                .params(owner, id).query(Long.class).optional().orElseThrow(RunService::notFound);
        if (current != revision) throw new ResponseStatusException(HttpStatus.CONFLICT, "RUN_REVISION_CONFLICT");
    }

    RunDetail get(String owner, UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM runs WHERE owner = ? AND id = ?")
                .params(owner, id).query(DETAIL).optional().orElseThrow(RunService::notFound);
    }

    RunPage list(String owner, int limit, String cursor) {
        if (limit < 1 || limit > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String select = "SELECT " + COLUMNS + " FROM runs WHERE owner = ?";
        String order = " ORDER BY performed_at DESC, id DESC LIMIT ?";
        JdbcClient.StatementSpec query;
        if (cursor == null) {
            query = jdbc.sql(select + order).params(owner, limit + 1);
        } else {
            var anchor = resolveCursor(owner, cursor);
            query = jdbc.sql(select + " AND (performed_at, id) < (?, ?)" + order)
                    .params(owner, anchor.performedAt(), anchor.runId(), limit + 1);
        }
        var rows = query.query(DETAIL).list();
        if (rows.size() <= limit) return new RunPage(rows, null);
        var page = rows.subList(0, limit);
        String next = Base64.getUrlEncoder().withoutPadding().encodeToString(
                page.getLast().runId().toString().getBytes(StandardCharsets.UTF_8));
        return new RunPage(page, next);
    }

    private RunDetail resolveCursor(String owner, String cursor) {
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            UUID id = UUID.fromString(decoded);
            if (!id.toString().equals(decoded)) throw new IllegalArgumentException();
            return get(owner, id);
        } catch (IllegalArgumentException | ResponseStatusException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "RUN_NOT_FOUND");
    }
}
