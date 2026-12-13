package com.sportsplatform.trainingservice;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkoutControllerTest {
    @Test
    void obtainsOwnerFromJwtSubjectWhenReadingWorkout() {
        WorkoutService service = mock(WorkoutService.class);
        WorkoutController controller = new WorkoutController(service, new WorkoutPreviewParser());
        UUID workoutId = UUID.randomUUID();
        WorkoutDetail workout = new WorkoutDetail(workoutId, 1, OffsetDateTime.parse("2026-12-08T10:15:00Z"), List.of());
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("opaque-owner")
                .issuedAt(Instant.parse("2026-12-12T10:00:00Z"))
                .expiresAt(Instant.parse("2026-12-12T11:00:00Z"))
                .build();
        when(service.get("opaque-owner", workoutId)).thenReturn(workout);

        assertEquals(workout, controller.get(jwt, workoutId));
        verify(service).get("opaque-owner", workoutId);
    }

    @Test
    void rejectsPageLimitsOutsideSupportedRange() {
        WorkoutController controller = new WorkoutController(mock(WorkoutService.class), new WorkoutPreviewParser());
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("owner")
                .issuedAt(Instant.parse("2026-12-12T10:00:00Z"))
                .expiresAt(Instant.parse("2026-12-12T11:00:00Z"))
                .build();

        ResponseStatusException failure = assertThrows(ResponseStatusException.class,
                () -> controller.list(jwt, 101, null));

        assertEquals(HttpStatus.BAD_REQUEST, failure.getStatusCode());
    }
}
