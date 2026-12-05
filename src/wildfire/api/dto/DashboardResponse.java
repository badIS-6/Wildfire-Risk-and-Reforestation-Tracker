package wildfire.api.dto;

import java.util.Map;

public record DashboardResponse(
        String country,
        int monitoredRegions,
        int criticalAlerts,
        double totalBurnedHa,
        int reforestationZones,
        double averageSurvivalRate,
        Map<String, Integer> riskDistribution,
        Map<Integer, Double> yearlyBurnedHa,
        Map<String, Double> landCoverTotals) {
}
