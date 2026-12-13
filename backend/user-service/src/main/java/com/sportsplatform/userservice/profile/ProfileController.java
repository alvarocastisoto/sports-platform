package com.sportsplatform.userservice.profile;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/users/me")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "401", description = "Se requiere un access token válido", content = @Content)
class ProfileController {
    private final ProfileService service;

    ProfileController(ProfileService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Consultar el perfil propio")
    @ApiResponse(responseCode = "200", useReturnTypeSchema = true,
            description = "Perfil guardado o, por defecto, UTC, METRIC y listas vacías")
    Profile get(@AuthenticationPrincipal Jwt jwt) {
        return service.get(jwt.getSubject());
    }

    @PutMapping
    @Operation(summary = "Crear o reemplazar el perfil propio")
    @ApiResponse(responseCode = "200", description = "Perfil guardado", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Perfil inválido", content = @Content(
            mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    Profile replace(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Profile profile) {
        return service.replace(jwt.getSubject(), profile);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class,
            ResponseStatusException.class})
    ProblemDetail invalidProfile() {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Revisa los campos del perfil.");
        problem.setProperty("code", "INVALID_PROFILE");
        return problem;
    }
}
