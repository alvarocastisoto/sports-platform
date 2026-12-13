package com.sportsplatform.userservice;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
class UserServiceApplicationTest {
    private static final String PROFILE = "/api/v1/users/me";
    private static final String DEFAULTS = """
            {"timeZone":"UTC","unitSystem":"METRIC","sports":[],"goals":[]}
            """;
    private static final String PREFERENCES = """
            {"timeZone":"Europe/Madrid","unitSystem":"IMPERIAL","sports":["Remo","Carrera"],"goals":["Correr 5 km"]}
            """;
    private static final String DATABASE = "user_test";
    private static final String USERNAME = "user_service_test";
    private static final String PASSWORD = "user-test-password";

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.7")
            .withInitScript("database-init.sql");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MockMvc mvc;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("USER_DB_URL", () -> databaseUrl(DATABASE));
        registry.add("USER_DB_USERNAME", () -> USERNAME);
        registry.add("USER_DB_PASSWORD", () -> PASSWORD);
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

    @Test
    void readsDefaultsWithoutWritingAndIsolatesBothAccountsOnReplacement() throws Exception {
        expectProfile("one", DEFAULTS);
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM user_profiles WHERE subject = 'one'", Integer.class));
        replace("one", PREFERENCES);
        expectProfile("two", DEFAULTS);
        replace("two", PREFERENCES.replace("Europe/Madrid", "Asia/Tokyo"));
        expectProfile("one", PREFERENCES);
        replace("one", DEFAULTS);
        expectProfile("one", DEFAULTS);
        expectProfile("two", PREFERENCES.replace("Europe/Madrid", "Asia/Tokyo"));
        assertEquals(2, jdbc.queryForObject(
                "SELECT count(*) FROM user_profiles WHERE subject IN ('one', 'two')", Integer.class));
    }

    @Test
    void rejectsInvalidInputWithoutChangingTheStoredProfile() throws Exception {
        replace("original", PREFERENCES);
        for (String invalid : List.of(
                "{}", DEFAULTS.replace("UTC", "+02:00"), DEFAULTS.replace("UTC", "Europe/Unknown"),
                DEFAULTS.replace("METRIC", "CUSTOM"), DEFAULTS.replace("\"METRIC\"", "0"),
                DEFAULTS.replace("\"METRIC\"", "1"),
                DEFAULTS.replace("\"METRIC\"", "\"0\""), DEFAULTS.replace("\"METRIC\"", "\"1\""),
                DEFAULTS.replace("{", "{\"userId\":\"one\","),
                DEFAULTS.replace("{", "{\"password\":\"ignored\","),
                DEFAULTS.replace("[]", "null"), DEFAULTS.replace("[]", "[null]"),
                DEFAULTS.replace("[]", "[true]"), DEFAULTS.replace("[]", "[7]"),
                DEFAULTS.replace("[]", "[\" \"]"), DEFAULTS.replace("[]", "[\"A\",\" A \"]"),
                DEFAULTS.replace("[]", "[\"A\\nB\"]"),
                DEFAULTS.replace("[]", "[\"1\",\"2\",\"3\",\"4\",\"5\",\"6\",\"7\",\"8\",\"9\",\"10\",\"11\"]"),
                PREFERENCES.replace("Remo", "x".repeat(51)), PREFERENCES.replace("Correr 5 km", "x".repeat(201)))) {
            mvc.perform(put(PROFILE).with(jwt().jwt(token -> token.subject("original")))
                            .contentType("application/json").content(invalid))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                    .andExpect(jsonPath("$.code").value("INVALID_PROFILE"));
        }
        expectProfile("original", PREFERENCES);
    }

    @Test
    void protectsTheProfileAndDescribesItInOpenApi() throws Exception {
        mvc.perform(get(PROFILE)).andExpect(status().isUnauthorized());
        mvc.perform(put(PROFILE).contentType("application/json").content(DEFAULTS)).andExpect(status().isUnauthorized());
        mvc.perform(get(PROFILE).header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v3/api-docs").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/v1/users/me'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/users/me'].put.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/users/me'].put.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/users/me'].put.security[0].bearerAuth").isArray())
                .andExpect(jsonPath("$.components.schemas.Profile.properties.timeZone.default").value("UTC"))
                .andExpect(jsonPath("$.components.schemas.Profile.properties.goals.maxItems").value(10));
    }

    private void expectProfile(String subject, String expected) throws Exception {
        mvc.perform(get(PROFILE).with(jwt().jwt(token -> token.subject(subject))))
                .andExpect(status().isOk()).andExpect(content().json(expected, JsonCompareMode.STRICT));
    }

    private void replace(String subject, String profile) throws Exception {
        mvc.perform(put(PROFILE).with(jwt().jwt(token -> token.subject(subject)))
                        .contentType("application/json").content(profile))
                .andExpect(status().isOk()).andExpect(content().json(profile, JsonCompareMode.STRICT));
    }

    private static String databaseUrl(String database) {
        return POSTGRES.getJdbcUrl().replaceFirst("/[^/?]+(?=\\?|$)", "/" + database);
    }
}
