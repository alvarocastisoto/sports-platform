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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@SpringBootTest(properties = "training.outbox.scheduling-enabled=false")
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

    private static final String CATALOG = "/api/v1/workouts/catalog";
    private static final String PRESS = """
            {"name":"Press francés","variant":"Sentado","equipment":"Barra","aliases":["Tríceps"]}
            """;

    private static final String WORKOUTS = "/api/v1/workouts";
    private static final String SESSION = """
            {"performedAt":"2026-12-08T10:15:00Z","exercises":[{"exerciseName":"Press",
             "sets":[{"repetitions":8,"weight":10,"weightUnit":"kg","weightMode":"TOTAL"}]}]}
            """;
    private static final String EDIT = """
            {"performedAt":"2026-12-09T10:15:00Z","exercises":[{"exerciseName":"Remo",
             "sets":[{"repetitions":6,"weight":12.345,"weightUnit":"lb","weightMode":"PER_DUMBBELL","rpe":7.5},
                     {"repetitions":4,"weight":11,"weightUnit":"kg","weightMode":"TOTAL"}]}]}
            """;

    private String createSession(String subject) throws Exception {
        return mvc.perform(post(WORKOUTS).with(jwt().jwt(token -> token.subject(subject)))
                        .contentType("application/json").content(SESSION))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.revision").value(1))
                .andReturn().getResponse().getHeader("Location");
    }

    @Test
    void replacesAndDeletesOnlyOwnCurrentRevision() throws Exception {
        String path = createSession("edit-owner");
        UUID id = UUID.fromString(path.substring(WORKOUTS.length() + 1));
        var owner = jwt().jwt(token -> token.subject("edit-owner"));
        var other = jwt().jwt(token -> token.subject("edit-other"));
        mvc.perform(put(path + "?revision=1").contentType("application/json").content(EDIT))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete(path + "?revision=1")).andExpect(status().isUnauthorized());
        for (String query : List.of("", "?revision=", "?revision=abc", "?revision=0", "?revision=-1")) {
            mvc.perform(put(path + query).with(owner).contentType("application/json").content(EDIT))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
            mvc.perform(delete(path + query).with(owner)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        for (int revision : List.of(1, 2)) {
            mvc.perform(put(path + "?revision=" + revision).with(other).contentType("application/json").content(EDIT))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("WORKOUT_NOT_FOUND"));
            mvc.perform(delete(path + "?revision=" + revision).with(other)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("WORKOUT_NOT_FOUND"));
        }
        mvc.perform(put(path + "?revision=1").with(owner).contentType("application/json")
                        .content(EDIT.replace("12.345", "12.3456")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(put(path + "?revision=1").with(owner).contentType("application/json").content(EDIT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.workoutId").value(id.toString()))
                .andExpect(jsonPath("$.exercises[0].sets[0].weight").value(12.345))
                .andExpect(jsonPath("$.exercises[0].sets[0].weightUnit").value("lb"))
                .andExpect(jsonPath("$.exercises[0].sets[0].weightMode").value("PER_DUMBBELL"))
                .andExpect(jsonPath("$.exercises[0].sets[0].rpe").value(7.5));
        mvc.perform(put(path + "?revision=1").with(owner).contentType("application/json").content(SESSION))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WORKOUT_REVISION_CONFLICT"));
        mvc.perform(delete(path + "?revision=1").with(owner)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORKOUT_REVISION_CONFLICT"));
        mvc.perform(get(path).with(owner)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.exercises[0].exerciseName").value("Remo"))
                .andExpect(jsonPath("$.exercises[0].sets[1].repetitions").value(4));
        mvc.perform(get(WORKOUTS).with(owner)).andExpect(jsonPath("$.items[0].performedAt").value("2026-12-09T10:15:00Z"));
        mvc.perform(delete(path + "?revision=2").with(owner)).andExpect(status().isNoContent())
                .andExpect(content().string(""));
        mvc.perform(get(path).with(owner)).andExpect(status().isNotFound());
        mvc.perform(get(WORKOUTS).with(owner)).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(delete(path + "?revision=2").with(owner)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WORKOUT_NOT_FOUND"));
        mvc.perform(put(path + "?revision=2").with(owner).contentType("application/json").content(EDIT))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("WORKOUT_NOT_FOUND"));
        assertEquals(List.of(1L, 2L, 3L), jdbc.sql("SELECT revision FROM workout_outbox WHERE workout_id = ? ORDER BY revision")
                .param(id).query(Long.class).list());
        assertEquals(3L, jdbc.sql("SELECT revision FROM workout_deletions WHERE workout_id = ?")
                .param(id).query(Long.class).single());
        assertEquals(0, jdbc.sql("SELECT count(*) FROM workout_sets WHERE workout_id = ?")
                .param(id).query(Integer.class).single());
        assertEquals(0, jdbc.sql("SELECT count(*) FROM workout_exercises WHERE workout_id = ?")
                .param(id).query(Integer.class).single());
    }

    @Test
    void rollsBackTheEntireReplacementWhenSecondExerciseIsForeign() throws Exception {
        String path = createSession("rollback-owner");
        var owner = jwt().jwt(token -> token.subject("rollback-owner"));
        String foreign = mvc.perform(post(CATALOG).with(jwt().jwt(token -> token.subject("rollback-other")))
                        .contentType("application/json").content(PRESS))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        String invalid = """
                {"performedAt":"2026-12-09T10:15:00Z","exercises":[
                 {"exerciseName":"Remo","sets":[{"repetitions":4,"weight":11,"weightUnit":"kg","weightMode":"TOTAL"}]},
                 {"exerciseId":"%s","exerciseName":"Triceps",
                  "sets":[{"repetitions":6,"weight":12,"weightUnit":"kg","weightMode":"TOTAL"}]}]}
                """.formatted(foreign.substring(CATALOG.length() + 1));
        mvc.perform(put(path + "?revision=1").with(owner).contentType("application/json").content(invalid))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("EXERCISE_NOT_FOUND"));
        mvc.perform(get(path).with(owner)).andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.performedAt").value("2026-12-08T10:15:00Z"))
                .andExpect(jsonPath("$.exercises.length()").value(1))
                .andExpect(jsonPath("$.exercises[0].exerciseName").value("Press"))
                .andExpect(jsonPath("$.exercises[0].sets[0].repetitions").value(8));
    }

    @Test
    void keepsFreeTextUnlinkedButResolvesANewExercise() throws Exception {
        String path = createSession("free-text-owner");
        var owner = jwt().jwt(token -> token.subject("free-text-owner"));
        String catalog = mvc.perform(post(CATALOG).with(owner).contentType("application/json")
                        .content("{\"name\":\"Press\",\"aliases\":[\"Banca\"]}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        mvc.perform(put(path + "?revision=1").with(owner).contentType("application/json")
                        .content(SESSION.replace("10:15", "11:15")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.exercises[0].exerciseId").doesNotExist());
        mvc.perform(put(path + "?revision=2").with(owner).contentType("application/json")
                        .content(SESSION.replace("Press", "Banca")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.exercises[0].exerciseId")
                        .value(catalog.substring(CATALOG.length() + 1)));
    }

    @Test
    void concurrentUpdatesWithTheSameRevisionHaveOneWinner() throws Exception {
        String path = createSession("race-owner");
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = List.of(EDIT, SESSION).stream().map(body -> pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return mvc.perform(put(path + "?revision=1").with(jwt().jwt(token -> token.subject("race-owner")))
                        .contentType("application/json").content(body)).andReturn().getResponse().getStatus();
            })).toList();
            assertEquals(Set.of(200, 409), Set.of(results.getFirst().get(15, TimeUnit.SECONDS),
                    results.getLast().get(15, TimeUnit.SECONDS)));
        }
        assertEquals(2, jdbc.sql("SELECT count(*) FROM workout_outbox WHERE workout_id = ?")
                .param(UUID.fromString(path.substring(WORKOUTS.length() + 1))).query(Integer.class).single());
        mvc.perform(get(path).with(jwt().jwt(token -> token.subject("race-owner"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2));
    }

    @Test
    void managesPrivateCatalogAndRejectsNormalizedDuplicates() throws Exception {
        var owner = jwt().jwt(token -> token.subject("catalog-a"));
        var other = jwt().jwt(token -> token.subject("catalog-b"));
        mvc.perform(get(CATALOG)).andExpect(status().isUnauthorized());
        mvc.perform(post(CATALOG).contentType("application/json").content(PRESS)).andExpect(status().isUnauthorized());
        String location = mvc.perform(post(CATALOG).with(owner).contentType("application/json").content(PRESS))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.exerciseId").isNotEmpty())
                .andReturn().getResponse().getHeader("Location");
        mvc.perform(get(location).with(owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.aliases[0]").value("Tríceps"));
        for (String term : List.of("FRANCES", "trice", "TRI\u0301CEPS", "bárra", "sentado")) {
            mvc.perform(get(CATALOG).param("q", term).with(owner)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].name").value("Press francés"));
        }
        mvc.perform(post(CATALOG).with(owner).contentType("application/json").content("""
                        {"name":" PRESS  frances ","variant":"sentádo","equipment":"barra"}
                        """)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_EXERCISE"));
        mvc.perform(post(CATALOG).with(owner).contentType("application/json")
                        .content("{\"name\":\"Remo\",\"aliases\":[\"Espalda\",\"espálda\"]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(CATALOG).with(other)).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get(location).with(other)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EXERCISE_NOT_FOUND"));
        mvc.perform(put(location).with(other).contentType("application/json").content(PRESS))
                .andExpect(status().isNotFound());
        mvc.perform(delete(location).with(other)).andExpect(status().isNotFound());
        mvc.perform(post(CATALOG).with(other).contentType("application/json").content(PRESS))
                .andExpect(status().isCreated());
        mvc.perform(put(location).with(owner).contentType("application/json")
                        .content("{\"name\":\"Extensión\",\"aliases\":[\"Polea\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.aliases[0]").value("Polea"));
        mvc.perform(get(CATALOG).param("q", "triceps").with(owner)).andExpect(jsonPath("$").isEmpty());
        mvc.perform(delete(location).with(owner)).andExpect(status().isNoContent());
        mvc.perform(get(location).with(owner)).andExpect(status().isNotFound());
        mvc.perform(get(CATALOG).with(other)).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void resolvesOnlyUnambiguousNamesAndKeepsHistoricalLinksAfterRetirement() throws Exception {
        var owner = jwt().jwt(token -> token.subject("workout-catalog-owner"));
        var other = jwt().jwt(token -> token.subject("workout-catalog-other"));
        String location = mvc.perform(post(CATALOG).with(owner).contentType("application/json").content(PRESS))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        String id = location.substring(CATALOG.length() + 1);
        String preview = "{\"text\":\"Triceps: 1x8 @ 10 kg total\"}";
        String request = """
                {"performedAt":"2026-12-08T10:15:00Z","exercises":[{"exerciseName":"Triceps",
                 "sets":[{"repetitions":8,"weight":10,"weightUnit":"kg","weightMode":"TOTAL"}]}]}
                """;
        String selected = request.replace("\"exerciseName\"", "\"exerciseId\":\"" + id + "\",\"exerciseName\"");
        mvc.perform(post("/api/v1/workouts/preview").with(owner).contentType("application/json").content(preview))
                .andExpect(status().isOk()).andExpect(jsonPath("$.exercises[0].exerciseId").value(id))
                .andExpect(jsonPath("$.exercises[0].exerciseName").value("Triceps"));
        mvc.perform(post("/api/v1/workouts/preview").with(other).contentType("application/json").content(preview))
                .andExpect(status().isOk()).andExpect(jsonPath("$.exercises[0].exerciseId").doesNotExist());
        mvc.perform(post("/api/v1/workouts").with(owner).contentType("application/json").content(request))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.exercises[0].exerciseId").value(id));
        mvc.perform(post("/api/v1/workouts").with(other).contentType("application/json").content(selected))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/workouts").with(owner).contentType("application/json")
                        .content(selected.replace("Triceps", "Remo"))).andExpect(status().isBadRequest());
        mvc.perform(post(CATALOG).with(owner).contentType("application/json").content(PRESS.replace("Sentado", "De pie")))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/workouts/preview").with(owner).contentType("application/json").content(preview))
                .andExpect(status().isOk()).andExpect(jsonPath("$.exercises[0].exerciseId").doesNotExist());
        for (String name : List.of("Triceps", "Press francés", "Propio", "Propio")) {
            mvc.perform(post("/api/v1/workouts").with(owner).contentType("application/json")
                            .content(request.replace("Triceps", name))).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.exercises[0].exerciseName").value(name))
                    .andExpect(jsonPath("$.exercises[0].exerciseId").doesNotExist());
        }
        mvc.perform(get(CATALOG).with(owner)).andExpect(jsonPath("$.length()").value(2));
        String workout = mvc.perform(post("/api/v1/workouts").with(owner).contentType("application/json").content(selected))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        mvc.perform(put(location).with(owner).contentType("application/json").content("{\"name\":\"Otro\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.exerciseId").value(id));
        mvc.perform(put(workout + "?revision=1").with(owner).contentType("application/json").content(selected))
                .andExpect(status().isOk()).andExpect(jsonPath("$.exercises[0].exerciseId").value(id));
        mvc.perform(delete(location).with(owner)).andExpect(status().isNoContent());
        mvc.perform(put(workout + "?revision=2").with(owner).contentType("application/json")
                        .content(selected.replace("Triceps", "Otro")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("EXERCISE_NOT_FOUND"));
        mvc.perform(put(workout + "?revision=2").with(owner).contentType("application/json").content(selected))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(3))
                .andExpect(jsonPath("$.exercises[0].exerciseId").value(id));
        mvc.perform(post("/api/v1/workouts").with(owner).contentType("application/json").content(selected))
                .andExpect(status().isNotFound());
        mvc.perform(get(workout).with(owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.exercises[0].exerciseName").value("Triceps"))
                .andExpect(jsonPath("$.exercises[0].exerciseId").value(id));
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
                List.of(new ExerciseInput(null, "Squat", List.of(invalidSet))));
        assertThrows(ResponseStatusException.class, () -> workoutService.create("owner-d", invalidWorkout));
        mvc.perform(get("/api/v1/workouts").with(jwt().jwt(token -> token.subject("owner-d"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void publishesBearerSecurityAndWorkoutContractsInOpenApi() throws Exception {
        var api = mvc.perform(get("/v3/api-docs").with(jwt().jwt(token -> token.subject("openapi-reader"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/v1/workouts/catalog'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workouts/catalog/{exerciseId}'].delete.responses['204']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workouts'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workouts'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workouts'].post.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workouts/{workoutId}'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workouts'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/workouts/{workoutId}'].get").exists());

        String detail = "$.paths['/api/v1/workouts/{workoutId}']";
        api.andExpect(jsonPath("$.components.schemas.WorkoutDetail.properties.revision.format").value("int64"))
                .andExpect(jsonPath(detail + ".put.responses['200']").exists())
                .andExpect(jsonPath(detail + ".delete.responses['204']").exists());
        for (String method : List.of("put", "delete")) {
            api.andExpect(jsonPath(detail + "." + method + ".parameters[?(@.name == 'revision' && @.required == true)]")
                    .isNotEmpty());
        }
        for (String response : List.of(
                "['/api/v1/workouts/{workoutId}'].put.responses['409']",
                "['/api/v1/workouts/{workoutId}'].delete.responses['409']",
                "['/api/v1/workouts'].post.responses['404']",
                "['/api/v1/workouts/catalog'].post.responses['409']",
                "['/api/v1/workouts/catalog/{exerciseId}'].get.responses['404']",
                "['/api/v1/workouts/catalog/{exerciseId}'].put.responses['404']",
                "['/api/v1/workouts/catalog/{exerciseId}'].put.responses['409']",
                "['/api/v1/workouts/catalog/{exerciseId}'].delete.responses['404']")) {
            api.andExpect(jsonPath("$.paths" + response + ".content['application/problem+json'].schema['$ref']")
                    .value("#/components/schemas/ProblemDetail"));
        }

    }

    @Test
    void previewsVariableLoadsAndResolvesCorrectionsOnlyInTheOwnersCatalog() throws Exception {
        var owner = jwt().jwt(token -> token.subject("draft-owner"));
        String location = mvc.perform(post(CATALOG).with(owner).contentType("application/json").content(PRESS))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        String id = location.substring(CATALOG.length() + 1);
        String change = "{\"text\":\"Cambia ejercicio 2 por Triceps\"}";
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post(WORKOUTS + "/preview").with(owner).contentType("application/json").content("""
                    {"text":"Triceps 8x20 kg y 10/9/8 con 17,5 kg por mancuerna RPE 8"}
                    """))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.exercises[0].exerciseId").value(id))
                    .andExpect(jsonPath("$.exercises[0].sets.length()").value(4))
                    .andExpect(jsonPath("$.exercises[0].sets[2].repetitions").value(9))
                    .andExpect(jsonPath("$.exercises[0].sets[2].weight").value(17.5))
                    .andExpect(jsonPath("$.exercises[0].sets[0].rpe").doesNotExist());
        }
        mvc.perform(post(WORKOUTS + "/preview").with(owner).contentType("application/json").content(change))
                .andExpect(status().isOk()).andExpect(jsonPath("$.correction.exerciseId").value(id));
        mvc.perform(post(WORKOUTS + "/preview").with(jwt().jwt(token -> token.subject("draft-other")))
                        .contentType("application/json").content(change))
                .andExpect(status().isOk()).andExpect(jsonPath("$.correction.exerciseId").doesNotExist());
        mvc.perform(post(CATALOG).with(owner).contentType("application/json").content(PRESS.replace("Sentado", "De pie")))
                .andExpect(status().isCreated());
        mvc.perform(post(WORKOUTS + "/preview").with(owner).contentType("application/json").content(change))
                .andExpect(status().isOk()).andExpect(jsonPath("$.correction.exerciseId").doesNotExist())
                .andExpect(jsonPath("$.ambiguousExercises[0]").value(2));
        assertEquals(0, jdbc.sql("SELECT COUNT(*) FROM workouts WHERE owner = 'draft-owner'")
                .query(Integer.class).single());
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
