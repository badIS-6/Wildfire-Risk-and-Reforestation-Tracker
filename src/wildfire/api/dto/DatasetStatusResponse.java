package wildfire.api.dto;

public record DatasetStatusResponse(
        boolean loaded,
        String country,
        int regionCount,
        String sourceFile,
        String message) {
}
