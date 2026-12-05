package wildfire.api.dto;

import java.util.Map;

public record ZoneResponse(
        String areaId,
        String regionName,
        String countryName,
        String zoneType,
        double totalBurnedHa,
        double riskScore,
        String riskLevel,
        boolean alert,
        String summary,
        Map<Integer, Double> yearlyBurnedHa,
        Double temperatureC,
        Double humidityPct,
        Double vegetationDryness,
        String treeSpecies,
        Integer treesPlanted,
        Integer treesSurvived,
        Integer plantingYear,
        Double survivalRate) {
}
