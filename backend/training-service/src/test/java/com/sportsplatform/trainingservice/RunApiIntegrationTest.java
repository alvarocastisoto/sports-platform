package com.sportsplatform.trainingservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "training.outbox.scheduling-enabled=false")
@AutoConfigureMockMvc
@Testcontainers
class RunApiIntegrationTest {
    private static final String RUNS = "/api/v1/workouts/runs";
    private static final String BODY = """
            {"performedAt":"2026-12-01T01:15:00+02:00","distanceMeters":3000,"elapsedSeconds":1080}
            """;
    private static final String EDIT = """
            {"performedAt":"2026-12-02T10:00:00Z","distanceMeters":2000,"elapsedSeconds":721,"movingSeconds":660}
            """;

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.7");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("TRAINING_DB_URL", POSTGRES::getJdbcUrl);
        registry.add("TRAINING_DB_USERNAME", POSTGRES::getUsername);
        registry.add("TRAINING_DB_PASSWORD", POSTGRES::getPassword);
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired ObjectMapper mapper;

    private final String subject = UUID.randomUUID().toString();
    private final RequestPostProcessor owner = jwt().jwt(token -> token.subject(subject));
    private final RequestPostProcessor other = jwt().jwt(token -> token.subject("other"));

    private String create() throws Exception {
        return mvc.perform(post(RUNS).with(owner).contentType("application/json").content(BODY))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.performedAt").value("2026-11-30T23:15:00Z"))
                .andExpect(jsonPath("$.elapsedPaceSecondsPerKm").value(360.0))
                .andExpect(jsonPath("$.movingSeconds").value(nullValue()))
                .andExpect(jsonPath("$.movingPaceSecondsPerKm").value(nullValue()))
                .andReturn().getResponse().getHeader("Location");
    }

    @Test
    void restrictsReadsAndWritesToTheOwnerAndRejectsStaleRevisions() throws Exception {
        String path = create();
        UUID id = UUID.fromString(path.substring(RUNS.length() + 1));
        mvc.perform(get(path).with(other)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RUN_NOT_FOUND"));
        mvc.perform(get(RUNS).with(other)).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get("/api/v1/workouts").with(owner)).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(put(path + "?revision=1").with(other).contentType("application/json").content(EDIT))
                .andExpect(status().isNotFound());
        mvc.perform(delete(path + "?revision=2").with(other)).andExpect(status().isNotFound());
        mvc.perform(put(path + "?revision=1").with(owner).contentType("application/json").content(EDIT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.runId").value(id.toString()))
                .andExpect(jsonPath("$.elapsedPaceSecondsPerKm").value(360.5))
                .andExpect(jsonPath("$.movingPaceSecondsPerKm").value(330.0));
        mvc.perform(put(path + "?revision=1").with(owner).contentType("application/json").content(BODY))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RUN_REVISION_CONFLICT"));
        mvc.perform(delete(path + "?revision=1").with(owner)).andExpect(status().isConflict());
        mvc.perform(get(path).with(owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.performedAt").value("2026-12-02T10:00:00Z"))
                .andExpect(jsonPath("$.distanceMeters").value(2000))
                .andExpect(jsonPath("$.elapsedSeconds").value(721))
                .andExpect(jsonPath("$.movingSeconds").value(660));
        mvc.perform(delete(path + "?revision=2").with(owner)).andExpect(status().isNoContent());
        mvc.perform(get(path).with(owner)).andExpect(status().isNotFound());
        mvc.perform(get(RUNS).with(owner)).andExpect(jsonPath("$.items").isEmpty());
        assertEquals(3L, jdbc.sql("SELECT revision FROM run_deletions WHERE run_id = ?")
                .param(id).query(Long.class).single());
        assertEquals(List.of(1L, 2L, 3L), jdbc.sql("SELECT revision FROM run_outbox WHERE run_id = ? ORDER BY revision")
                .param(id).query(Long.class).list());
    }

    @Test
    void requiresAuthenticationAndPositiveRevision() throws Exception {
        String path = create();
        mvc.perform(get(RUNS)).andExpect(status().isUnauthorized());
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(post(RUNS).contentType("application/json").content(BODY)).andExpect(status().isUnauthorized());
        mvc.perform(put(path + "?revision=1").contentType("application/json").content(EDIT))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete(path + "?revision=1")).andExpect(status().isUnauthorized());
        for (String query : List.of("", "?revision=0", "?revision=-1", "?revision=1.5")) {
            mvc.perform(put(path + query).with(owner).contentType("application/json").content(EDIT))
                    .andExpect(status().isBadRequest());
            mvc.perform(delete(path + query).with(owner)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void rejectsMissingInvalidAndCoercedMeasurements() throws Exception {
        for (String invalid : List.of("{}", BODY.replace("3000", "0"), BODY.replace("3000", "null"),
                BODY.replace("3000", "1.5"), BODY.replace("1080", "-1"), BODY.replace("1080", "null"),
                BODY.replace("1080", "3.1"), BODY.replace("1080", "\"123\""),
                BODY.replace("2026", "+300000"), BODY.replace("2026", "0000"),
                BODY.replace("+02:00", ""), BODY.replace("\"2026-12-01T01:15:00+02:00\"", "123"),
                EDIT.replace("660", "722"), EDIT.replace("660", "0"), EDIT.replace("660", "1.1"),
                BODY.replace("}", ",\"owner\":\"other\"}"))) {
            mvc.perform(post(RUNS).with(owner).contentType("application/json").content(invalid))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        mvc.perform(get(RUNS).with(owner)).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(post(RUNS).with(owner).contentType("application/json").content(EDIT.replace("660", "721")))
                .andExpect(status().isCreated());
        assertEquals("MANUAL", jdbc.sql("SELECT source FROM runs WHERE owner = ?").param(subject).query(String.class).single());
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbc.sql("UPDATE runs SET moving_seconds = elapsed_seconds + 1 WHERE owner = ?").param(subject).update());
    }

    @Test
    void paginatesByTimeThenIdAndRejectsForeignOrMalformedCursors() throws Exception {
        String first = create().substring(RUNS.length() + 1);
        String second = create().substring(RUNS.length() + 1);
        String higher = first.compareTo(second) > 0 ? first : second;
        String lower = first.equals(higher) ? second : first;
        mvc.perform(post(RUNS).with(owner).contentType("application/json").content(EDIT.replace("660", "null")))
                .andExpect(status().isCreated());
        var page = mvc.perform(get(RUNS).with(owner).param("limit", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].distanceMeters").value(2000))
                .andExpect(jsonPath("$.items[1].runId").value(higher)).andReturn().getResponse();
        String cursor = mapper.readTree(page.getContentAsString()).get("nextCursor").asString();
        mvc.perform(get(RUNS).with(owner).param("cursor", cursor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].runId").value(lower))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
        mvc.perform(get(RUNS).with(other).param("cursor", cursor)).andExpect(status().isBadRequest());
        for (String query : List.of("?cursor=bad", "?limit=0", "?limit=101")) {
            mvc.perform(get(RUNS + query).with(owner)).andExpect(status().isBadRequest());
        }
    }
}
