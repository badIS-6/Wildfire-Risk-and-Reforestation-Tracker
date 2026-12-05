package wildfire.api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ReforestationRequest(
        @NotBlank(message = "species is required") String species,
        @NotNull @Min(1) Integer treesPlanted,
        @NotNull @Min(0) Integer treesSurvived,
        @NotNull @Min(2000) Integer plantingYear) {
}
