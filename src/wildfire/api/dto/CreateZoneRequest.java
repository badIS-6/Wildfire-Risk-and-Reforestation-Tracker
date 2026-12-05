package wildfire.api.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateZoneRequest(
        @NotBlank(message = "areaId is required") String areaId,
        @NotBlank(message = "regionName is required") String regionName,
        @NotNull @DecimalMin("-50.0") @DecimalMax("65.0") Double temperatureC,
        @NotNull @DecimalMin("0.0") @DecimalMax("100.0") Double humidityPct,
        @NotNull @DecimalMin("0.0") @DecimalMax("10.0") Double vegetationDryness) {
}
