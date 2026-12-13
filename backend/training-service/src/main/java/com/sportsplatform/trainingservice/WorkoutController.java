package com.sportsplatform.trainingservice;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Content;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workouts")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", description = "Se requiere un access token válido", content = @Content)
@ApiResponse(responseCode = "400", description = "Entrada inválida", content = @Content(
        mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
class WorkoutController {
    private final WorkoutService service;
    private final WorkoutPreviewParser previewParser;

    WorkoutController(WorkoutService service, WorkoutPreviewParser previewParser) {
        this.service = service;
        this.previewParser = previewParser;
    }

    @PostMapping("/preview")
    @ApiResponse(responseCode = "200", description = "Vista previa sin guardar cambios", useReturnTypeSchema = true)
    WorkoutPreview preview(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PreviewTextRequest request) {
        return service.resolvePreview(jwt.getSubject(), previewParser.parse(request.text()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "Sesión registrada", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Ejercicio no disponible", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    ResponseEntity<WorkoutDetail> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateWorkout request) {
        WorkoutDetail created = service.create(jwt.getSubject(), request);
        URI location = URI.create("/api/v1/workouts/" + created.workoutId());
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    @ApiResponse(responseCode = "200", description = "Sesiones propias, más recientes primero", useReturnTypeSchema = true)
    WorkoutPage list(@AuthenticationPrincipal Jwt jwt,
                     @Parameter(schema = @Schema(minimum = "1", maximum = "100", defaultValue = "20"))
                     @RequestParam(defaultValue = "20") int limit,
                     @Parameter(description = "Cursor opaco devuelto en la página anterior")
                     @RequestParam(required = false) String cursor) {
        if (limit < 1 || limit > 100) throw badRequest();
        return service.list(jwt.getSubject(), limit, cursor);
    }

    @PutMapping("/{workoutId}")
    @ApiResponse(responseCode = "200", description = "Sesión reemplazada con la nueva revisión", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Sesión o ejercicio no disponible", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Revisión obsoleta (WORKOUT_REVISION_CONFLICT)", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    WorkoutDetail update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID workoutId,
                         @Parameter(schema = @Schema(minimum = "1")) @RequestParam long revision,
                         @Valid @RequestBody CreateWorkout request) {
        if (revision < 1) throw badRequest();
        return service.update(jwt.getSubject(), workoutId, revision, request);
    }

    @DeleteMapping("/{workoutId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "Sesión eliminada", content = @Content)
    @ApiResponse(responseCode = "404", description = "Sesión inexistente o ajena", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Revisión obsoleta (WORKOUT_REVISION_CONFLICT)", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID workoutId,
                @Parameter(schema = @Schema(minimum = "1")) @RequestParam long revision) {
        if (revision < 1) throw badRequest();
        service.delete(jwt.getSubject(), workoutId, revision);
    }

    @GetMapping("/{workoutId}")
    @ApiResponse(responseCode = "200", description = "Detalle de la sesión propia", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Sesión inexistente o ajena", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    WorkoutDetail get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID workoutId) {
        return service.get(jwt.getSubject(), workoutId);
    }

    private static ResponseStatusException badRequest() { return new ResponseStatusException(HttpStatus.BAD_REQUEST); }
}
