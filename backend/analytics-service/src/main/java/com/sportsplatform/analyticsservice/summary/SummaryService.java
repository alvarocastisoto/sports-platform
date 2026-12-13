package com.sportsplatform.analyticsservice.summary;

import com.sportsplatform.analyticsservice.projection.WorkoutEvent.Exercise;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

@Service
class SummaryService {
    private static final String WORKOUTS = """
            SELECT workout_id, performed_at, exercises
            FROM analytics_workouts
            WHERE subject_id = ? AND NOT deleted AND performed_at >= ? AND performed_at < ?
            ORDER BY performed_at, workout_id
            """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    SummaryService(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public Summary summarize(String subject, LocalDate from, LocalDate to, ZoneId zone, String bucket) {
        var window = new SummaryWindow(from, to, zone, bucket, Instant.now());
        jdbc.query(WORKOUTS, query -> {
            query.setFetchSize(50);
            query.setString(1, subject);
            query.setTimestamp(2, Timestamp.from(from.atStartOfDay(zone).toInstant()));
            query.setTimestamp(3, Timestamp.from(to.atStartOfDay(zone).toInstant()));
        }, row -> {
            window.add(row.getObject("workout_id", UUID.class), row.getTimestamp("performed_at").toInstant(),
                    mapper.readValue(row.getString("exercises"), Exercise[].class));
        });
        return window.result();
    }
}
