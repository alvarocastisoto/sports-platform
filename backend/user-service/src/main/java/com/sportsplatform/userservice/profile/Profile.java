package com.sportsplatform.userservice.profile;

import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
record Profile(
        @NotBlank @Schema(description = "Zona horaria IANA", defaultValue = "UTC", example = "Europe/Madrid")
        String timeZone,
        @NotNull @Schema(defaultValue = "METRIC") UnitSystem unitSystem,
        @ArraySchema(maxItems = 10, uniqueItems = true, schema = @Schema(type = "string", maxLength = 50))
        @NotNull @Size(max = 10) List<@NotBlank @Size(max = 50) @Pattern(regexp = "[^\\p{Cntrl}]+") String> sports,
        @ArraySchema(maxItems = 10, uniqueItems = true, schema = @Schema(type = "string", maxLength = 200))
        @NotNull @Size(max = 10) List<@NotBlank @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]+") String> goals
) {
    enum UnitSystem { METRIC, IMPERIAL }

    static Profile defaults() {
        return new Profile("UTC", UnitSystem.METRIC, List.of(), List.of());
    }
}
