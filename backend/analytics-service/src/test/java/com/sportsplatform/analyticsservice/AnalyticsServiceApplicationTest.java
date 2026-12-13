package com.sportsplatform.analyticsservice;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.kafka.KafkaContainer;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
class AnalyticsServiceApplicationTest {
    private static final String DATABASE = "analytics_test";
    private static final String USERNAME = "analytics_service_test";
    private static final String PASSWORD = "analytics-test-password";

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.7-alpine")
            .withInitScript("database-init.sql");

    @Container
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.4.0");

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private MockMvc mvc;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("ANALYTICS_DB_URL", () -> databaseUrl(DATABASE));
        registry.add("ANALYTICS_DB_USERNAME", () -> USERNAME);
        registry.add("ANALYTICS_DB_PASSWORD", () -> PASSWORD);
    }

    @Test
    void healthAndDatasourceUseTheDedicatedDatabase() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/actuator/health"))
                .timeout(Duration.ofSeconds(5))
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("UP", new JSONObject(response.body()).getString("status"));
        }
        assertEquals(DATABASE, jdbc.queryForObject("SELECT current_database()", String.class));
        assertEquals(USERNAME, jdbc.queryForObject("SELECT current_user", String.class));
    }

    private static String databaseUrl(String database) {
        return POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(?=\\?|$)", "/" + database);
    }

    private static final String PATH = "/api/v1/analytics/summary";
    private static final String QUERY = PATH + "?from=2026-03-23&to=2026-03-30&zone=Europe/Madrid&bucket=week";

    @Test
    void projectsOnlyOwnWorkoutsWithinLocalDstBoundaries() throws Exception {
        publish("2026-03-22T22:59:59Z", "one");
        String workout = publish("2026-03-22T23:00:00Z", "one");
        publish("2026-03-29T22:00:00Z", "one");
        publish("2026-03-23T00:00:00Z", "two");
        publish("2026-10-24T22:00:00Z", "one");
        publish("2026-10-25T22:59:59Z", "one");
        publish("2026-10-25T23:00:00Z", "one");
        await().atMost(Duration.ofSeconds(45)).untilAsserted(() ->
                assertEquals(7, jdbc.queryForObject("SELECT count(*) FROM analytics_workouts", Integer.class)));

        mvc.perform(get(QUERY).with(jwt().jwt(token -> token.subject("one"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.periods[0].sessions").value(1))
                .andExpect(jsonPath("$.periods[0].strength[0].volumeKgReps").value(240))
                .andExpect(jsonPath("$.periods[0].strength[0].estimatedOneRepMaxKg").value(38.0))
                .andExpect(jsonPath("$.periods[0].strength[0].bestSingleKg").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(get(QUERY + "&subjectId=one").with(jwt().jwt(token -> token.subject("other"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.periods[0].sessions").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.periods[0].strength").value(org.hamcrest.Matchers.nullValue()));
        mvc.perform(get(PATH + "?from=2026-10-25&to=2026-10-26&zone=Europe/Madrid&bucket=month")
                        .with(jwt().jwt(token -> token.subject("one"))))
                .andExpect(jsonPath("$.periods[0].partial").value(true))
                .andExpect(jsonPath("$.periods[0].sessions").value(2));

        sendRevision(workout, 2, """
                {"eventId":"%s","eventType":"WorkoutUpdated","schemaVersion":1,"occurredAt":"2026-12-01T12:00:00Z",
                 "workoutId":"%s","revision":2,"subjectId":"one","performedAt":"2026-03-24T11:00:00Z",
                 "exercises":[{"exerciseName":"Press","sets":[{"repetitions":1,"weight":42,
                 "weightUnit":"kg","weightMode":"TOTAL"}]}]}
                """.formatted(UUID.randomUUID(), workout));
        mvc.perform(get(QUERY).with(jwt().jwt(token -> token.subject("one"))))
                .andExpect(jsonPath("$.periods[0].strength[0].volumeKgReps").value(42))
                .andExpect(jsonPath("$.personalRecords[0].bestSingle.kg").value(42))
                .andExpect(jsonPath("$.personalRecords[0].loadRecord.workoutId").value(workout));
        sendRevision(workout, 3, """
                {"eventId":"%s","eventType":"WorkoutDeleted","schemaVersion":1,"occurredAt":"2026-12-02T12:00:00Z",
                 "workoutId":"%s","revision":3}
                """.formatted(UUID.randomUUID(), workout));
        mvc.perform(get(QUERY).with(jwt().jwt(token -> token.subject("one"))))
                .andExpect(jsonPath("$.periods[0].sessions").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.personalRecords").isEmpty());
    }

    private void sendRevision(String id, int revision, String payload) throws Exception {
        kafka.send("training.workouts.v1", id, payload).get(30, TimeUnit.SECONDS);
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertEquals(revision, jdbc.queryForObject("SELECT revision FROM analytics_workouts WHERE workout_id = ?",
                        Integer.class, UUID.fromString(id))));
    }

    private String publish(String performedAt, String subject) throws Exception {
        String id = UUID.randomUUID().toString();
        String event = """
                {"eventId":"%s","eventType":"WorkoutRecorded","schemaVersion":1,"occurredAt":"2026-12-01T12:00:00Z",
                 "workoutId":"%s","revision":1,"subjectId":"%s","performedAt":"%s",
                 "exercises":[{"exerciseName":"Press","sets":[{"repetitions":8,"weight":30.000,
                 "weightUnit":"kg","weightMode":"TOTAL","rpe":9}]}]}
                """.formatted(UUID.randomUUID(), id, subject, performedAt);
        kafka.send("training.workouts.v1", id, event).get(30, TimeUnit.SECONDS);
        return id;
    }

    @Test
    void securesSummaryAndOpenApiAndRejectsInvalidWindows() throws Exception {
        mvc.perform(get(QUERY)).andExpect(status().isUnauthorized());
        mvc.perform(get(QUERY).header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v3/api-docs").with(jwt())).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + PATH + "'].get.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.components.schemas.Strength.properties.volumeKgReps").exists());
        for (String invalid : new String[]{PATH, QUERY.replace("week", "day"), QUERY.replace("Madrid", "Unknown"),
                QUERY.replace("03-23", "02-30"), QUERY.replace("03-23", "03-30"),
                QUERY.replace("2026-03-23", "2025-03-23")}) {
            mvc.perform(get(invalid).with(jwt())).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
    }
}
