package com.sportsplatform.trainingservice;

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
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workouts/catalog")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", description = "Se requiere un access token válido", content = @Content)
@ApiResponse(responseCode = "400", description = "Entrada inválida", content = @Content(
        mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
class ExerciseCatalogController {
    private final ExerciseCatalog catalog;

    ExerciseCatalogController(ExerciseCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    @ApiResponse(responseCode = "200", description = "Hasta 50 ejercicios propios activos", useReturnTypeSchema = true)
    List<CatalogExercise> search(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "") String q) {
        return catalog.search(jwt.getSubject(), q);
    }

    @GetMapping("/{exerciseId}")
    @ApiResponse(responseCode = "200", description = "Ejercicio propio", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Ejercicio no disponible", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    CatalogExercise get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID exerciseId) {
        return catalog.get(jwt.getSubject(), exerciseId);
    }

    @PostMapping
    @ApiResponse(responseCode = "201", description = "Ejercicio creado", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409", description = "Ejercicio duplicado", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    ResponseEntity<CatalogExercise> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CatalogInput input) {
        CatalogExercise created = catalog.create(jwt.getSubject(), input);
        return ResponseEntity.created(URI.create("/api/v1/workouts/catalog/" + created.exerciseId())).body(created);
    }

    @PutMapping("/{exerciseId}")
    @ApiResponse(responseCode = "200", description = "Ejercicio actualizado", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Ejercicio no disponible", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Ejercicio duplicado", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    CatalogExercise update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID exerciseId,
                           @Valid @RequestBody CatalogInput input) {
        return catalog.update(jwt.getSubject(), exerciseId, input);
    }

    @DeleteMapping("/{exerciseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "Ejercicio retirado del catálogo")
    @ApiResponse(responseCode = "404", description = "Ejercicio no disponible", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID exerciseId) {
        catalog.delete(jwt.getSubject(), exerciseId);
    }
}
