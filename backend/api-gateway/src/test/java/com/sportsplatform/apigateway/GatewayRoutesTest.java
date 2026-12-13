package com.sportsplatform.apigateway;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayRoutesTest {

    private static final String WEB_ORIGIN = "http://localhost:4200";
    private static final RSAKey SIGNING_KEY = signingKey();
    private static final HttpServer JWKS = startJwks();
    private static final HttpServer USER = startUpstream("user");
    private static final HttpServer TRAINING = startUpstream("training");
    private static final HttpServer ANALYTICS = startUpstream("analytics");

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void serviceUrls(DynamicPropertyRegistry registry) {
        registry.add("USER_SERVICE_URL", () -> origin(USER));
        registry.add("TRAINING_SERVICE_URL", () -> origin(TRAINING));
        registry.add("ANALYTICS_SERVICE_URL", () -> origin(ANALYTICS));
        registry.add("WEB_APP_ORIGIN", () -> WEB_ORIGIN);
        registry.add("OIDC_ISSUER_URI", () -> "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/realms/test");
    }

    @AfterAll
    static void stopUpstreams() {
        USER.stop(0);
        TRAINING.stop(0);
        ANALYTICS.stop(0);
        JWKS.stop(0);
    }

    @Test
    void routesUsersAndWorkoutsWithoutRewritingThePath() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            var profile = send(client, authenticatedRequest("/api/v1/users/me").GET());
            assertEquals(200, profile.statusCode());
            assertEquals("user GET /api/v1/users/me bearer=true", profile.body());

            var updated = send(client, authenticatedRequest("/api/v1/users/me")
                    .header("Content-Type", "application/json").PUT(HttpRequest.BodyPublishers.ofString("{}")));
            assertEquals(200, updated.statusCode());
            assertEquals("user PUT /api/v1/users/me bearer=true", updated.body());

            var history = send(client, authenticatedRequest("/api/v1/workouts?limit=20").GET());
            assertEquals(200, history.statusCode());
            assertEquals("training GET /api/v1/workouts?limit=20 bearer=true", history.body());
        }
    }

    @Test
    void forwardsAuthenticatedAnalyticsQueriesOnly() throws Exception {
        String path = "/api/v1/analytics/summary?from=2026-01-01&to=2026-02-01&zone=UTC&bucket=month";
        try (HttpClient client = HttpClient.newHttpClient()) {
            assertEquals(401, send(client, request(path).GET()).statusCode());
            var response = send(client, authenticatedRequest(path).GET());
            assertEquals(200, response.statusCode());
            assertEquals("analytics GET " + path + " bearer=true", response.body());
            assertEquals(404, send(client, authenticatedRequest("/api/v1/analytics/internal").GET()).statusCode());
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

            var android = send(client, preflight("https://localhost"));
            assertEquals(403, android.statusCode());
            assertTrue(android.headers().allValues("Access-Control-Allow-Origin").isEmpty());

            var profile = send(client, preflight(WEB_ORIGIN, "/api/v1/users/me", "PUT"));
            assertEquals(200, profile.statusCode());
            assertEquals(WEB_ORIGIN, profile.headers().firstValue("Access-Control-Allow-Origin").orElseThrow());
            assertEquals(403, send(client, preflight(WEB_ORIGIN, "/api/v1/workouts", "PUT")).statusCode());
            assertEquals(403, send(client, preflight("https://another.example", "/api/v1/users/me", "PUT")).statusCode());
            var rejected = send(client, preflight("https://another.example"));
            assertEquals(403, rejected.statusCode());
            assertEquals(0, rejected.headers().allValues("Access-Control-Allow-Origin").size());
        }
    }

    @Test
    void allowsWritesOnlyForCatalogAndWorkoutIds() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            for (String method : List.of("PUT", "DELETE")) {
                var catalogWrite = send(client,
                        preflight(WEB_ORIGIN, "/api/v1/workouts/catalog/exercise-id", method));
                assertEquals(200, catalogWrite.statusCode());
                assertTrue(catalogWrite.headers().firstValue("Access-Control-Allow-Methods").orElseThrow()
                        .contains(method));

                String detail = "/api/v1/workouts/" + java.util.UUID.randomUUID() + "?revision=1";
                assertEquals(200, send(client, preflight(WEB_ORIGIN, detail, method)).statusCode());
                assertEquals(403, send(client, preflight("https://another.example", detail, method)).statusCode());
                String run = "/api/v1/workouts/runs/" + java.util.UUID.randomUUID() + "?revision=1";
                assertEquals(200, send(client, preflight(WEB_ORIGIN, run, method)).statusCode());
                assertEquals(403, send(client, preflight("https://another.example", run, method)).statusCode());
                for (String path : List.of("/api/v1/workouts/runs", "/api/v1/workouts/runs/bad-id",
                        "/api/v1/workouts/existing-id", "/api/v1/workouts/preview",
                        "/api/v1/workouts", "/api/v1/users/" + java.util.UUID.randomUUID())) {
                    assertEquals(403, send(client, preflight(WEB_ORIGIN, path, method)).statusCode());
                }
            }
        }
    }

    private HttpRequest.Builder preflight(String origin) {
        return preflight(origin, "/api/v1/workouts", "POST");
    }

    private HttpRequest.Builder preflight(String origin, String path, String method) {
        return request(path)
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", origin)
                .header("Access-Control-Request-Method", method)
                .header("Access-Control-Request-Headers", "Authorization, Content-Type");
    }

    @Test
    void preservesTheGatewayAuthenticationRequirement() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            var denied = send(client, request("/api/v1/users/me").header("Origin", WEB_ORIGIN).GET());
            assertEquals(401, denied.statusCode());
            assertEquals(WEB_ORIGIN, denied.headers().firstValue("Access-Control-Allow-Origin").orElseThrow());
            assertEquals(401, send(client, request("/api/v1/users/me")
                    .header("Authorization", "Basic dGVzdDp0ZXN0").GET()).statusCode());
        }
    }

    private HttpRequest.Builder authenticatedRequest(String path) {
        return request(path).header("Authorization", "Bearer " + accessToken());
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
                    boolean bearerForwarded = exchange.getRequestHeaders().getFirst("Authorization") != null
                            && exchange.getRequestHeaders().getFirst("Authorization").startsWith("Bearer ");
                    String bearer = exchange.getRequestHeaders().getFirst("Authorization");
                    if (bearer == null || !bearer.startsWith("Bearer ")) {
                        exchange.sendResponseHeaders(401, -1);
                        return;
                    }
                    var response = (service + " " + exchange.getRequestMethod() + " "
                            + exchange.getRequestURI() + " bearer=" + bearerForwarded).getBytes(StandardCharsets.UTF_8);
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

    private static RSAKey signingKey() {
        try {
            return new com.nimbusds.jose.jwk.gen.RSAKeyGenerator(2048).keyID("gateway-routes").generate();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static HttpServer startJwks() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            var publicKey = new RSAKey.Builder(SIGNING_KEY.toRSAPublicKey()).keyID("gateway-routes").build();
            byte[] body = ("{\"keys\":[" + publicKey.toJSONString() + "]}").getBytes(StandardCharsets.UTF_8);
            server.createContext("/realms/test/protocol/openid-connect/certs", exchange -> {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String accessToken() {
        try {
            Instant now = Instant.now();
            var claims = new JWTClaimsSet.Builder().issuer(
                            "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/realms/test")
                    .subject("gateway-test-subject").audience(List.of("sports-platform-api"))
                    .issueTime(Date.from(now.minusSeconds(1))).expirationTime(Date.from(now.plusSeconds(60)))
                    .jwtID(UUID.randomUUID().toString()).build();
            var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("gateway-routes").build(), claims);
            jwt.sign(new RSASSASigner(SIGNING_KEY));
            return jwt.serialize();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
