package com.sportsplatform.trainingservice;

import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest(properties = "training.outbox.scheduling-enabled=false")
class WorkoutKafkaIntegrationTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.7");
    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0")
            .withEnv("KAFKA_MESSAGE_MAX_BYTES", "4194304");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("TRAINING_DB_URL", POSTGRES::getJdbcUrl);
        registry.add("TRAINING_DB_USERNAME", POSTGRES::getUsername);
        registry.add("TRAINING_DB_PASSWORD", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired WorkoutService workouts;
    @Autowired WorkoutRelay relay;
    @Autowired JdbcClient jdbc;
    @Autowired TransactionTemplate transactions;
    @Autowired ObjectMapper mapper;
    @Autowired DefaultKafkaProducerFactory<?, ?> producers;

    private CreateWorkout session(int repetitions) {
        var set = new SetInput(repetitions, new BigDecimal("12.345"), WeightUnit.lb,
                WeightMode.PER_DUMBBELL, new BigDecimal("9.5"));
        return new CreateWorkout(OffsetDateTime.parse("2026-12-10T12:00:00+02:00"),
                List.of(new ExerciseInput(null, "Remo", List.of(set))));
    }

    @Test
    void failedOutboxInsertRollsBackTheEntireWorkout() {
        jdbc.sql("ALTER TABLE workout_outbox ADD CONSTRAINT reject_insert CHECK (false) NOT VALID").update();
        try {
            assertThrows(DataIntegrityViolationException.class, () -> workouts.create("rollback", session(5)));
            assertEquals(0, jdbc.sql("SELECT count(*) FROM workouts WHERE owner = 'rollback'").query(Integer.class).single());
        } finally {
            jdbc.sql("ALTER TABLE workout_outbox DROP CONSTRAINT reject_insert").update();
        }
    }

    @Test
    void recoversFromBrokerOutageAndLostAckWithStableIdentity() {
        var job = new WorkoutPublication.PublicationJob(relay, jdbc);
        UUID id;
        producers.setBootstrapServersSupplier(() -> "127.0.0.1:1");
        producers.reset();
        try {
            id = workouts.create("subject", session(8)).workoutId();
            assertFalse(relay.publishNext());
            assertEquals(1, jdbc.sql("""
                    SELECT attempts FROM workout_outbox WHERE workout_id = ? AND published_at IS NULL
                    AND next_attempt_at > now()
                    """).param(id).query(Integer.class).single());
            assertEquals("DEGRADED", job.health().getStatus().getCode());
            jdbc.sql("UPDATE workout_outbox SET attempts = 11, next_attempt_at = now() WHERE workout_id = ?")
                    .param(id).update();
            assertFalse(relay.publishNext());
            assertTrue(jdbc.sql("SELECT quarantined FROM workout_outbox WHERE workout_id = ?")
                    .param(id).query(Boolean.class).single());
        } finally {
            producers.setBootstrapServersSupplier(KAFKA::getBootstrapServers);
            producers.reset();
        }

        jdbc.sql("UPDATE workout_outbox SET attempts = 0, quarantined = false, next_attempt_at = now() WHERE workout_id = ?")
                .param(id).update();
        transactions.executeWithoutResult(status -> {
            assertTrue(relay.publishNext());
            status.setRollbackOnly(); // Broker acknowledged, process lost the database commit.
        });
        assertTrue(relay.publishNext());
        workouts.update("subject", id, 1, session(6));
        workouts.delete("subject", id, 2);
        assertTrue(relay.publishNext());
        assertTrue(relay.publishNext());
        assertFalse(relay.publishNext());
        assertEquals("UP", job.health().getStatus().getCode());

        List<String> values = consume(id);
        assertEquals(4, values.size());
        assertEquals(values.getFirst(), values.get(1));
        var types = List.of("WorkoutRecorded", "WorkoutUpdated", "WorkoutDeleted");
        for (int revision = 1; revision <= 3; revision++) {
            var event = mapper.readTree(values.get(revision));
            assertEquals(types.get(revision - 1), event.get("eventType").asString());
            assertEquals(id.toString(), event.get("workoutId").asString());
            assertEquals(revision, event.get("revision").asInt());
            assertEquals(1, event.get("schemaVersion").asInt());
            Instant.parse(event.get("occurredAt").asString());
            assertEquals(jdbc.sql("SELECT event_id FROM workout_outbox WHERE workout_id = ? AND revision = ?")
                    .params(id, revision).query(UUID.class).single(), UUID.fromString(event.get("eventId").asString()));
            if (revision == 3) {
                assertEquals(6, event.size());
                assertFalse(event.has("subjectId"));
                assertFalse(event.has("exercises"));
                continue;
            }
            assertEquals("subject", event.get("subjectId").asString());
            assertEquals("2026-12-10T10:00:00Z", event.get("performedAt").asString());
            var exercise = event.get("exercises").get(0);
            assertTrue(exercise.get("exerciseId").isNull());
            assertEquals("Remo", exercise.get("exerciseName").asString());
            var set = exercise.get("sets").get(0);
            assertEquals(revision == 1 ? 8 : 6, set.get("repetitions").asInt());
            assertEquals("lb", set.get("weightUnit").asString());
            assertEquals("PER_DUMBBELL", set.get("weightMode").asString());
            assertEquals(new BigDecimal("12.345"), set.get("weight").decimalValue());
            assertEquals(new BigDecimal("9.5"), set.get("rpe").decimalValue());
        }
    }

    private List<String> consume(UUID id) {
        var values = new ArrayList<String>();
        try (var consumer = new KafkaConsumer<>(Map.of("bootstrap.servers", KAFKA.getBootstrapServers(),
                "group.id", UUID.randomUUID().toString(), "auto.offset.reset", "earliest",
                "enable.auto.commit", false), new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(WorkoutRelay.TOPIC));
            var deadline = Instant.now().plusSeconds(30);
            while (values.size() < 4 && Instant.now().isBefore(deadline)) {
                for (var record : consumer.poll(Duration.ofSeconds(1))) {
                    assertEquals(id.toString(), record.key());
                    values.add(record.value());
                }
            }
        }
        return values;
    }
}
