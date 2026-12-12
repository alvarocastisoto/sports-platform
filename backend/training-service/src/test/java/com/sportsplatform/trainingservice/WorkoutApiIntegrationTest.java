package com.sportsplatform.trainingservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.PostgreSQLContainer;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class WorkoutApiIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.7");

    @Autowired MockMvc mvc;
    @Autowired WorkoutService workoutService;
    @Autowired JdbcClient jdbc;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("TRAINING_DB_URL", POSTGRES::getJdbcUrl);
        registry.add("TRAINING_DB_USERNAME", POSTGRES::getUsername);
        registry.add("TRAINING_DB_PASSWORD", POSTGRES::getPassword);
    }

    @Test
    void createsReadsPagesAndIsolatesWorkouts() throws Exception {
        String request = """
                {"performedAt":"2026-12-08T10:15:00Z","exercises":[{"exerciseName":"Dumbbell press","sets":[{"repetitions":8,"weight":12.375,"weightUnit":"kg","weightMode":"PER_DUMBBELL","rpe":8.5}]}]}
                """;
        String id = mvc.perform(post("/api/v1/workouts").with(jwt().jwt(token -> token.subject("owner-a"))).with(csrf())
                        .contentType("application/json").content(request))
                .andExpect(status().isCreated()).andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/v1/workouts/")))
                .andExpect(jsonPath("$.exercises[0].sets[0].weight").value(12.375)).andReturn()
                .getResponse().getContentAsString();
        String workoutId = new com.fasterxml.jackson.databind.ObjectMapper().readTree(id).get("workoutId").asText();
        mvc.perform(post("/api/v1/workouts").with(jwt().jwt(token -> token.subject("owner-a"))).with(csrf())
                        .contentType("application/json").content(request))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/workouts/{id}", workoutId).with(jwt().jwt(token -> token.subject("owner-a"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.exercises[0].exerciseName").value("Dumbbell press"))
                .andExpect(jsonPath("$.exercises[0].sets[0].weight").value(12.375));
        mvc.perform(get("/api/v1/workouts/{id}", workoutId).with(jwt().jwt(token -> token.subject("owner-b"))))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("WORKOUT_NOT_FOUND"));
        mvc.perform(get("/api/v1/workouts").param("limit", "1").with(jwt().jwt(token -> token.subject("owner-b"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty()).andExpect(jsonPath("$.nextCursor").doesNotExist());
        mvc.perform(get("/api/v1/workouts").param("limit", "0").with(jwt().jwt(token -> token.subject("owner-a"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        String firstCursor = mvc.perform(get("/api/v1/workouts").param("limit", "1").with(jwt().jwt(token -> token.subject("owner-a"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.nextCursor").isNotEmpty()).andReturn().getResponse().getContentAsString();
        String cursor = new com.fasterxml.jackson.databind.ObjectMapper().readTree(firstCursor).get("nextCursor").asText();
        mvc.perform(get("/api/v1/workouts").param("limit", "1").param("cursor", cursor).with(jwt().jwt(token -> token.subject("owner-a"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.nextCursor").isEmpty());
        mvc.perform(get("/api/v1/workouts").param("cursor", cursor).with(jwt().jwt(token -> token.subject("owner-b"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void rejectsUnknownFieldsAndRollsBackPartialWrites() throws Exception {
        String extraOwner = """
                {"owner":"other","performedAt":"2026-12-08T10:15:00Z","exercises":[{"exerciseName":"Squat","sets":[{"repetitions":3,"weight":0,"weightUnit":"kg","weightMode":"TOTAL"}]}]}
                """;
        mvc.perform(post("/api/v1/workouts").with(jwt().jwt(token -> token.subject("owner-c"))).with(csrf()).contentType("application/json").content(extraOwner))
                .andExpect(status().isBadRequest());
        String invalidPrecision = """
                {"performedAt":"2026-12-08T10:15:00Z","exercises":[{"exerciseName":"Squat","sets":[{"repetitions":3,"weight":12345678.1234,"weightUnit":"kg","weightMode":"TOTAL"}]}]}
                """;
        mvc.perform(post("/api/v1/workouts").with(jwt().jwt(token -> token.subject("owner-c"))).with(csrf()).contentType("application/json").content(invalidPrecision))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/workouts").with(jwt().jwt(token -> token.subject("owner-c"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());

        SetInput invalidSet = new SetInput(3, new BigDecimal("1.2345"), WeightUnit.kg, WeightMode.TOTAL, null);
        CreateWorkout invalidWorkout = new CreateWorkout(OffsetDateTime.parse("2026-12-08T10:15:00Z"),
                List.of(new ExerciseInput("Squat", List.of(invalidSet))));
        assertThrows(ResponseStatusException.class, () -> workoutService.create("owner-d", invalidWorkout));
        mvc.perform(get("/api/v1/workouts").with(jwt().jwt(token -> token.subject("owner-d"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void publishesBearerSecurityAndWorkoutContractsInOpenApi() throws Exception {
        mvc.perform(get("/v3/api-docs").with(jwt().jwt(token -> token.subject("openapi-reader"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/v1/workouts'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workouts'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workouts'].post.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workouts/{workoutId}'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workouts'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workouts/{workoutId}'].get").exists());

    }

    @Test
    void previewsValidLinesAndIssuesWithoutPersistingAnything() throws Exception {
        String owner = "preview-owner";
        Integer before = jdbc.sql("SELECT COUNT(*) FROM workouts WHERE owner = :owner")
                .param("owner", owner).query(Integer.class).single();
        String text = "Press de banca: 3x8 @ 42,5 kg total rpe 8\n" +
                "Remo 2x10 20 kg";

        mvc.perform(post("/api/v1/workouts/preview").with(jwt().jwt(token -> token.subject(owner)))
                        .contentType("application/json").content("{\"text\":" +
                                new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(text) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exercises.length()").value(1))
                .andExpect(jsonPath("$.exercises[0].exerciseName").value("Press de banca"))
                .andExpect(jsonPath("$.exercises[0].sets.length()").value(3))
                .andExpect(jsonPath("$.exercises[0].sets[0].weight").value(42.5))
                .andExpect(jsonPath("$.issues.length()").value(1))
                .andExpect(jsonPath("$.issues[0].line").value(2));

        Integer after = jdbc.sql("SELECT COUNT(*) FROM workouts WHERE owner = :owner")
                .param("owner", owner).query(Integer.class).single();
        assertEquals(before, after);
    }

    @Test
    void requiresAuthenticationForPreview() throws Exception {
        mvc.perform(post("/api/v1/workouts/preview").contentType("application/json")
                        .content("{\"text\":\"Squat: 3x5 @ 60 kg total\"}"))
                .andExpect(status().isUnauthorized());
    }
}
