package com.sportsplatform.apigateway;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayRoutesTest {

    private static final String WEB_ORIGIN = "http://localhost:4200";
    private static final String USERNAME = "gateway-test";
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final HttpServer USER = startUpstream("user");
    private static final HttpServer TRAINING = startUpstream("training");

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void serviceUrls(DynamicPropertyRegistry registry) {
        registry.add("USER_SERVICE_URL", () -> origin(USER));
        registry.add("TRAINING_SERVICE_URL", () -> origin(TRAINING));
        registry.add("WEB_APP_ORIGIN", () -> WEB_ORIGIN);
        registry.add("spring.security.user.name", () -> USERNAME);
        registry.add("spring.security.user.password", () -> PASSWORD);
    }

    @AfterAll
    static void stopUpstreams() {
        USER.stop(0);
        TRAINING.stop(0);
    }

    @Test
    void routesUsersAndWorkoutsWithoutRewritingThePath() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            var profile = send(client, authenticatedRequest("/api/v1/users/me").GET());
            assertEquals(200, profile.statusCode());
            assertEquals("user GET /api/v1/users/me", profile.body());

            var history = send(client, authenticatedRequest("/api/v1/workouts?limit=20").GET());
            assertEquals(200, history.statusCode());
            assertEquals("training GET /api/v1/workouts?limit=20", history.body());
        }
    }

    @Test
    void returnsNotFoundForAnUnmappedPath() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            assertEquals(404, send(client, authenticatedRequest("/api/v1/unknown").GET()).statusCode());
        }
    }

    @Test
    void acceptsPreflightOnlyForTheConfiguredOrigin() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            var allowed = send(client, preflight(WEB_ORIGIN));
            assertEquals(200, allowed.statusCode());
            assertEquals(WEB_ORIGIN, allowed.headers().firstValue("Access-Control-Allow-Origin").orElseThrow());

            var rejected = send(client, preflight("https://another.example"));
            assertEquals(403, rejected.statusCode());
            assertEquals(0, rejected.headers().allValues("Access-Control-Allow-Origin").size());
        }
    }

    private HttpRequest.Builder preflight(String origin) {
        return request("/api/v1/workouts")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "Authorization, Content-Type");
    }

    @Test
    void preservesTheGatewayAuthenticationRequirement() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            assertEquals(401, send(client, request("/api/v1/users/me").GET()).statusCode());
        }
    }

    private HttpRequest.Builder authenticatedRequest(String path) {
        var credentials = Base64.getEncoder()
                .encodeToString((USERNAME + ":" + PASSWORD).getBytes(StandardCharsets.UTF_8));
        return request(path).header("Authorization", "Basic " + credentials);
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(5));
    }

    private static HttpResponse<String> send(HttpClient client, HttpRequest.Builder request)
            throws IOException, InterruptedException {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer startUpstream(String service) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                try (exchange) {
                    var response = (service + " " + exchange.getRequestMethod() + " "
                            + exchange.getRequestURI()).getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, response.length);
                    exchange.getResponseBody().write(response);
                }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot start test upstream " + service, exception);
        }
    }

    private static String origin(HttpServer server) {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
}
