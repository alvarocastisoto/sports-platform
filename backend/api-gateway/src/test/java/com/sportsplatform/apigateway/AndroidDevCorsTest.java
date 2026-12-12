package com.sportsplatform.apigateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"ANDROID_DEV_CORS_ENABLED=true", "WEB_APP_ORIGIN=http://localhost:4200"})
class AndroidDevCorsTest {

    private static final String ANDROID_ORIGIN = "https://localhost";
    private WebTestClient client;

    @BeforeEach
    void connect(@LocalServerPort int port) {
        client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:" + port).build();
    }

    @Test
    void allowsBothLocalOriginsWithoutExpandingMethods() {
        preflight(ANDROID_ORIGIN, "/api/v1/workouts", "POST")
                .expectStatus().isOk()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", ANDROID_ORIGIN);
        preflight("http://localhost:4200", "/api/v1/workouts", "POST")
                .expectStatus().isOk()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", "http://localhost:4200");
        preflight(ANDROID_ORIGIN, "/api/v1/workouts/catalog/exercise-id", "PUT")
                .expectStatus().isOk();
        preflight(ANDROID_ORIGIN, "/api/v1/workouts/existing-id", "PUT")
                .expectStatus().isForbidden();
    }

    @Test
    void rejectsLookalikeOrigin() {
        preflight("https://localhost.example", "/api/v1/workouts", "POST")
                .expectStatus().isForbidden()
                .expectHeader().doesNotExist("Access-Control-Allow-Origin");
    }

    @Test
    void stillRequiresAuthentication() {
        client.get().uri("/api/v1/workouts").header("Origin", ANDROID_ORIGIN)
                .exchange().expectStatus().isUnauthorized()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", ANDROID_ORIGIN);
    }

    private WebTestClient.ResponseSpec preflight(String origin, String path, String method) {
        return client.options().uri(path)
                .header("Origin", origin)
                .header("Access-Control-Request-Method", method)
                .header("Access-Control-Request-Headers", "Authorization, Content-Type")
                .exchange();
    }
}
