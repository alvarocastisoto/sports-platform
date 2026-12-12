package com.sportsplatform.integrationservice;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class IntegrationServiceApplicationTest {
    private static final String DATABASE = "integration_test";
    private static final String USERNAME = "integration_service_test";
    private static final String PASSWORD = "integration-test-password";

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.7")
            .withInitScript("database-init.sql");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("INTEGRATION_DB_URL", () -> databaseUrl(DATABASE));
        registry.add("INTEGRATION_DB_USERNAME", () -> USERNAME);
        registry.add("INTEGRATION_DB_PASSWORD", () -> PASSWORD);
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
}
