package com.sportsplatform.trainingservice;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workouts")
@SecurityRequirement(name = "bearerAuth")
class WorkoutController {
    private final WorkoutService service;

    WorkoutController(WorkoutService service) { this.service = service; }

    @PostMapping
    ResponseEntity<WorkoutDetail> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateWorkout request) {
        WorkoutDetail created = service.create(jwt.getSubject(), request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(created.workoutId()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    WorkoutPage list(@AuthenticationPrincipal Jwt jwt,
                     @RequestParam(defaultValue = "20") int limit,
                     @RequestParam(required = false) String cursor) {
        if (limit < 1 || limit > 100) throw badRequest();
        return service.list(jwt.getSubject(), limit, cursor);
    }

    @GetMapping("/{workoutId}")
    WorkoutDetail get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID workoutId) {
        return service.get(jwt.getSubject(), workoutId);
    }

    private static ResponseStatusException badRequest() { return new ResponseStatusException(HttpStatus.BAD_REQUEST); }
}

