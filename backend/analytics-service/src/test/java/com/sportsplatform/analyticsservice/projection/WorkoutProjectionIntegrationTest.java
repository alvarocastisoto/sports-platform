package com.sportsplatform.analyticsservice.projection;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers
class WorkoutProjectionIntegrationTest {
    private static final String TOPIC = "training.workouts.v1";
    private static final Duration TIMEOUT = Duration.ofSeconds(45);

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.7-alpine");
    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0")
            .withEnv("KAFKA_MESSAGE_MAX_BYTES", "4194304");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("ANALYTICS_DB_URL", POSTGRES::getJdbcUrl);
        registry.add("ANALYTICS_DB_USERNAME", POSTGRES::getUsername);
        registry.add("ANALYTICS_DB_PASSWORD", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("ANALYTICS_KAFKA_GROUP_ID", () -> "projection-test");
    }

    private final WorkoutProjection projection;
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final KafkaListenerEndpointRegistry listeners;

    @Autowired
    WorkoutProjectionIntegrationTest(WorkoutProjection projection, JdbcTemplate jdbc,
                                     KafkaTemplate<String, String> kafka, KafkaListenerEndpointRegistry listeners) {
        this.projection = projection;
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.listeners = listeners;
    }

    @Test
    void retriesRollBackThenStopWithoutAcknowledgingAndReplayRebuildsTheProjection() throws Exception {
        var listener = listeners.getListenerContainer("workoutProjectionListener");
        var partition = new TopicPartition(TOPIC, 0);
        UUID id = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        String original = snapshot(id, eventId, 1);
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            long invalid = publish(id, "{");
            awaitCommit(admin, partition, invalid + 1);
            assertEquals("INVALID_EVENT", jdbc.queryForObject("""
                    SELECT code FROM analytics_quarantine WHERE topic = ? AND partition_id = 0 AND record_offset = ?
                    """, String.class, TOPIC, invalid));

            jdbc.execute("ALTER TABLE analytics_workouts ADD CONSTRAINT simulate_failure CHECK (false) NOT VALID");
            long failed;
            try {
                failed = publish(id, original);
                await().atMost(TIMEOUT).until(() -> !listener.isRunning());
                assertEquals(failed, committed(admin, partition));
                assertEquals(0, count("SELECT count(*) FROM analytics_inbox WHERE event_id = ?", eventId));
            } finally {
                jdbc.execute("ALTER TABLE analytics_workouts DROP CONSTRAINT simulate_failure");
            }
            listener.start();
            awaitCommit(admin, partition, failed + 1);
            assertRevision(id, 1);
            publish(id, original);
            publish(id, snapshot(id, eventId, 8));
            publish(id, snapshot(id, UUID.randomUUID(), 3));
            long last = publish(id, snapshot(id, UUID.randomUUID(), 2));
            awaitCommit(admin, partition, last + 1);
            assertRevision(id, 3);

            listener.stop();
            jdbc.execute("TRUNCATE analytics_inbox, analytics_workouts");
            admin.alterConsumerGroupOffsets("projection-test", Map.of(partition, new OffsetAndMetadata(0)))
                    .all().get(15, TimeUnit.SECONDS);
            listener.start();
            awaitCommit(admin, partition, last + 1);
            assertRevision(id, 3);
            assertEquals(3, count("SELECT count(*) FROM analytics_inbox"));
            assertEquals(1, count("SELECT count(*) FROM analytics_quarantine WHERE partition_id = 0"));
        }
    }

    @Test
    void rejectsOwnerChangesAndRemovesAllPrivateDataEvenWhenDeletionArrivesFirst() {
        UUID id = UUID.randomUUID();
        consume(id, snapshot(id, UUID.randomUUID(), 2));
        consume(id, snapshot(id, UUID.randomUUID(), 3).replace("subject-a", "subject-b"));
        assertRevision(id, 2);
        assertEquals(1, count("SELECT count(*) FROM analytics_quarantine WHERE code = 'OWNER_MISMATCH'"));
        consume(id, deletion(id));
        assertDeleted(id);

        UUID another = UUID.randomUUID();
        consume(another, deletion(another));
        consume(another, snapshot(another, UUID.randomUUID(), 1));
        consume(another, snapshot(another, UUID.randomUUID(), 9));
        assertDeleted(another);
    }

    @Test
    void concurrentDuplicateAndCompetingRevisionsKeepTheLatestSnapshot() throws Exception {
        UUID id = UUID.randomUUID();
        var start = new CountDownLatch(1);
        var tasks = new ArrayList<Future<?>>();
        try (var executor = Executors.newFixedThreadPool(6)) {
            for (int revision = 1; revision <= 3; revision++) {
                String payload = snapshot(id, UUID.randomUUID(), revision);
                for (int copy = 0; copy < 2; copy++) {
                    tasks.add(executor.submit(() -> {
                        assertTrue(start.await(10, TimeUnit.SECONDS));
                        consume(id, payload);
                        return null;
                    }));
                }
            }
            start.countDown();
            for (var task : tasks) {
                task.get(15, TimeUnit.SECONDS);
            }
        }
        assertRevision(id, 3);
    }

    private long publish(UUID id, String payload) throws Exception {
        return kafka.send(TOPIC, 0, id.toString(), payload).get(30, TimeUnit.SECONDS).getRecordMetadata().offset();
    }

    private long committed(Admin admin, TopicPartition partition) throws Exception {
        var offsets = admin.listConsumerGroupOffsets("projection-test").partitionsToOffsetAndMetadata()
                .get(10, TimeUnit.SECONDS);
        return offsets.containsKey(partition) ? offsets.get(partition).offset() : -1;
    }

    private void awaitCommit(Admin admin, TopicPartition partition, long expected) {
        await().atMost(TIMEOUT).until(() -> committed(admin, partition) == expected);
    }

    private void consume(UUID id, String payload) {
        projection.consume(new ConsumerRecord<>(TOPIC, 1, 0, id.toString(), payload.getBytes(StandardCharsets.UTF_8)));
    }

    private int count(String sql, Object... parameters) {
        return jdbc.queryForObject(sql, Integer.class, parameters);
    }

    private void assertRevision(UUID id, int revision) {
        assertEquals(1, count("""
                SELECT count(*) FROM analytics_workouts
                WHERE workout_id = ? AND revision = ? AND NOT deleted AND subject_id = 'subject-a'
                  AND exercises #>> '{0,sets,0,repetitions}' = ?
                  AND exercises::text NOT LIKE '%ignored%'
                """, id, revision, Integer.toString(revision)));
    }

    private void assertDeleted(UUID id) {
        assertEquals(1, count("""
                SELECT count(*) FROM analytics_workouts WHERE workout_id = ? AND revision = 4 AND deleted
                  AND subject_id IS NULL AND performed_at IS NULL AND exercises IS NULL
                """, id));
    }

    static String snapshot(UUID id, UUID event, int revision) {
        return """
                {"workoutId":"%s","eventId":"%s","revision":%d,"eventType":"%s","schemaVersion":1,
                 "occurredAt":"2026-12-01T10:00:00Z","performedAt":"2026-12-01T09:00:00Z","subjectId":"subject-a",
                 "exercises":[{"exerciseId":null,"exerciseName":"A","ignored":true,"sets":[
                   {"repetitions":%d,"weight":12.345,"weightUnit":"lb","weightMode":"TOTAL","rpe":null,"ignored":1}
                 ]}],"ignored":true}
                """.formatted(id, event, revision, revision == 1 ? "WorkoutRecorded" : "WorkoutUpdated", revision);
    }

    private String deletion(UUID id) {
        return """
                {"workoutId":"%s","eventId":"%s","revision":4,"eventType":"WorkoutDeleted",
                 "schemaVersion":1,"occurredAt":"2026-12-01T10:00:00Z"}
                """.formatted(id, UUID.randomUUID());
    }
}
