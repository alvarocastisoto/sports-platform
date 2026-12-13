package com.sportsplatform.analyticsservice.summary;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Set;

@RestController
class SummaryController {
    private final SummaryService service;

    SummaryController(SummaryService service) {
        this.service = service;
    }

    @Operation(summary = "Fuerza por semana ISO o mes natural del sujeto autenticado",
            description = "Intervalo local [from, to) de 1 a 366 días. Volumen en kg·rep por modalidad. "
                    + "Solo se comparan períodos consecutivos completos. Sin cobertura se devuelve null.",
            security = @SecurityRequirement(name = "bearerAuth"))
    @ApiResponse(responseCode = "200", description = "Períodos en orden cronológico", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Consulta inválida", content = @Content)
    @ApiResponse(responseCode = "401", description = "Falta un token válido", content = @Content)
    @GetMapping("/api/v1/analytics/summary")
    Summary summary(@AuthenticationPrincipal Jwt jwt,
                    @Parameter(schema = @Schema(format = "date")) @RequestParam String from,
                    @Parameter(schema = @Schema(format = "date")) @RequestParam String to,
                    @Parameter(example = "Europe/Madrid") @RequestParam String zone,
                    @Parameter(schema = @Schema(allowableValues = {"week", "month"})) @RequestParam String bucket) {
        LocalDate start = LocalDate.parse(from);
        LocalDate end = LocalDate.parse(to);
        long days = ChronoUnit.DAYS.between(start, end);
        if (days < 1 || days > 366 || start.getYear() < 1 || end.getYear() > 9999
                || !ZoneId.getAvailableZoneIds().contains(zone) || !Set.of("week", "month").contains(bucket)) {
            throw new DateTimeException("Invalid window");
        }
        return service.summarize(jwt.getSubject(), start, end, ZoneId.of(zone), bucket);
    }

    @ExceptionHandler({DateTimeException.class, MissingServletRequestParameterException.class})
    ProblemDetail invalidRequest() {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Indica fechas ISO de 1 a 366 días, una zona IANA y week o month.");
        problem.setProperty("code", "INVALID_REQUEST");
        return problem;
    }
}
