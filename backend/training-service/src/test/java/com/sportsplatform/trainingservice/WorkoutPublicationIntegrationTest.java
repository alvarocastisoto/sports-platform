package com.sportsplatform.trainingservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext
class WorkoutPublicationIntegrationTest extends WorkoutBrokerTestSupport {
    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;

    @Test
    void scheduledPublisherDrainsRestWritesAndReportsHealth() throws Exception {
        mvc.perform(post("/api/v1/workouts").with(jwt().jwt(token -> token.subject("scheduler")))
                        .contentType("application/json").content("""
                        {"performedAt":"2026-12-08T10:15:00Z","exercises":[{"exerciseName":"Press",
                         "sets":[{"repetitions":8,"weight":10,"weightUnit":"kg","weightMode":"TOTAL"}]}]}
                        """))
                .andExpect(status().isCreated());

        await().atMost(Duration.ofSeconds(45)).untilAsserted(() ->
                assertEquals(1, jdbc.sql("SELECT count(*) FROM workout_outbox WHERE published_at IS NOT NULL")
                        .query(Integer.class).single()));
        mvc.perform(get("/actuator/health/workoutPublicationJob").with(jwt()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));

        jdbc.sql("UPDATE workout_outbox SET published_at = NULL, quarantined = true, attempts = 12").update();
        mvc.perform(get("/actuator/health/workoutPublicationJob").with(jwt()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DEGRADED"))
                .andExpect(jsonPath("$.details").doesNotExist());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP")).andExpect(jsonPath("$.components").doesNotExist());
    }
}
