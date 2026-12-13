package com.sportsplatform.trainingservice;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workouts/runs")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", description = "Se requiere un access token válido", content = @Content)
@ApiResponse(responseCode = "400", description = "Entrada inválida", content = @Content(
        mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
class RunController {
    private final RunService service;

    RunController(RunService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "Carrera registrada", useReturnTypeSchema = true)
    ResponseEntity<RunDetail> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateRun request) {
        var created = service.create(jwt.getSubject(), request);
        return ResponseEntity.created(URI.create("/api/v1/workouts/runs/" + created.runId())).body(created);
    }

    @GetMapping
    RunPage list(@AuthenticationPrincipal Jwt jwt,
                 @Parameter(schema = @Schema(minimum = "1", maximum = "100", defaultValue = "20"))
                 @RequestParam(defaultValue = "20") int limit,
                 @Parameter(description = "Cursor opaco devuelto en la página anterior")
                 @RequestParam(required = false) String cursor) {
        return service.list(jwt.getSubject(), limit, cursor);
    }

    @GetMapping("/{runId}")
    @ApiResponse(responseCode = "404", description = "Carrera inexistente o ajena", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    RunDetail get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID runId) {
        return service.get(jwt.getSubject(), runId);
    }

    @PutMapping("/{runId}")
    @ApiResponse(responseCode = "404", description = "Carrera inexistente o ajena", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Revisión obsoleta", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    RunDetail update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID runId,
                     @Parameter(schema = @Schema(minimum = "1")) @RequestParam long revision,
                     @Valid @RequestBody CreateRun request) {
        return service.update(jwt.getSubject(), runId, revision, request);
    }

    @DeleteMapping("/{runId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "404", description = "Carrera inexistente o ajena", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Revisión obsoleta", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID runId,
                @Parameter(schema = @Schema(minimum = "1")) @RequestParam long revision) {
        service.delete(jwt.getSubject(), runId, revision);
    }
}
