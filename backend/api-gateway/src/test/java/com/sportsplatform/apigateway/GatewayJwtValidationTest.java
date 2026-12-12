package com.sportsplatform.apigateway;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GatewayJwtValidationTest {

    @Test
    void validatesSignedAccessTokensAgainstLocalJwks() throws Exception {
        RSAKey trusted = new com.nimbusds.jose.jwk.gen.RSAKeyGenerator(2048).keyID("trusted").generate();
        RSAKey attacker = new com.nimbusds.jose.jwk.gen.RSAKeyGenerator(2048).keyID("trusted").generate();
        HttpServer jwks = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var publicKey = new RSAKey.Builder(trusted.toRSAPublicKey()).keyID("trusted").build();
        byte[] body = ("{\"keys\":[" + publicKey.toJSONString() + "]}").getBytes(StandardCharsets.UTF_8);
        jwks.createContext("/realms/test/protocol/openid-connect/certs", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        jwks.start();
        String issuer = "http://127.0.0.1:" + jwks.getAddress().getPort() + "/realms/test";
        try {
            ReactiveJwtDecoder decoder = new GatewaySecurityConfiguration().jwtDecoder(issuer);
            Instant now = Instant.now();
            assertEquals("member-42", decoder.decode(token(trusted, issuer, "member-42",
                    List.of("sports-platform-api"), now.minusSeconds(30), now.plusSeconds(60), null))
                    .block().getSubject());

            rejects(decoder, token(attacker, issuer, "member-42", List.of("sports-platform-api"),
                    now.minusSeconds(30), now.plusSeconds(60), null));
            rejects(decoder, token(trusted, "http://wrong-issuer", "member-42",
                    List.of("sports-platform-api"), now.minusSeconds(30), now.plusSeconds(60), null));
            rejects(decoder, token(trusted, issuer, "member-42", List.of("wrong-audience"),
                    now.minusSeconds(30), now.plusSeconds(60), null));
            rejects(decoder, token(trusted, issuer, "member-42", List.of("sports-platform-api"),
                    now.minusSeconds(300), now.minusSeconds(180), null));
            rejects(decoder, token(trusted, issuer, "member-42", List.of("sports-platform-api"),
                    now.minusSeconds(30), now.plusSeconds(240), now.plusSeconds(60)));
            rejects(decoder, token(trusted, issuer, "member-42", List.of("sports-platform-api"),
                    now.minusSeconds(30), now.plusSeconds(60), now.plusSeconds(90)));
            rejects(decoder, token(trusted, issuer, "member-42", List.of("sports-platform-web"),
                    now.minusSeconds(30), now.plusSeconds(60), null));
            rejects(decoder, token(trusted, issuer, " ", List.of("sports-platform-api"),
                    now.minusSeconds(30), now.plusSeconds(60), null));
            rejects(decoder, token(trusted, issuer, "member-42", null,
                    now.minusSeconds(30), now.plusSeconds(60), null));
            rejects(decoder, token(trusted, issuer, "member-42", List.of("sports-platform-api"),
                    now.minusSeconds(30), null, null));
        } finally {
            jwks.stop(0);
        }
    }

    private static void rejects(ReactiveJwtDecoder decoder, String token) {
        assertThrows(JwtException.class, () -> decoder.decode(token).block());
    }

    private static String token(RSAKey key, String issuer, String subject, List<String> audiences,
                                Instant issuedAt, Instant expiresAt, Instant notBefore) throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer(issuer).jwtID(UUID.randomUUID().toString());
        if (subject != null) claims.subject(subject);
        if (audiences != null) claims.audience(audiences);
        if (issuedAt != null) claims.issueTime(Date.from(issuedAt));
        if (expiresAt != null) claims.expirationTime(Date.from(expiresAt));
        if (notBefore != null) claims.notBeforeTime(Date.from(notBefore));
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("trusted").build(), claims.build());
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }
}
