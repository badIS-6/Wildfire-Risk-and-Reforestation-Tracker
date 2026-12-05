package wildfire.api.dto;

import jakarta.validation.constraints.NotBlank;

public record LoadDatasetRequest(@NotBlank(message = "Country is required") String country) {
}
