package wildfire;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class DatasetManager {

    private List<MonitoredArea> areas;
    private String loadedCountry;

    public DatasetManager() {
        this.areas = new ArrayList<>();
        this.loadedCountry = "";
    }

    public void loadCountryFromCsv(String csvPath, String countryFilter) throws IOException, InvalidDataException {
        if (countryFilter == null || countryFilter.isBlank()) {
            throw new InvalidDataException("Country filter cannot be empty.");
        }
        String target = countryFilter.trim();
        Map<String, ForestZone> regionMap = new LinkedHashMap<>();

        try (BufferedReader reader = new BufferedReader(new FileReader(csvPath))) {
            String header = reader.readLine();
            if (header == null) {
                throw new InvalidDataException("CSV file is empty.");
            }
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                String[] parts = parseCsvLine(line);
                if (parts.length < 11) {
                    continue;
                }
                String country = parts[3].trim();
                String gid0 = parts[2].trim();
                if (!country.equalsIgnoreCase(target) && !gid0.equalsIgnoreCase(target)) {
                    continue;
                }

                int year = Integer.parseInt(parts[0].trim());
                String gid1 = parts[4].trim();
                String region = parts[5].trim();
                double forest = Double.parseDouble(parts[6].trim());
                double savannas = Double.parseDouble(parts[7].trim());
                double shrublands = Double.parseDouble(parts[8].trim());
                double croplands = Double.parseDouble(parts[9].trim());
                double other = Double.parseDouble(parts[10].trim());

                ForestZone zone = regionMap.get(gid1);
                if (zone == null) {
                    zone = new ForestZone(gid1, region, country);
                    regionMap.put(gid1, zone);
                }
                zone.addYearlyRecord(year, forest, savannas, shrublands, croplands, other);
            }
        } catch (NumberFormatException e) {
            throw new InvalidDataException("Malformed numeric value in CSV: " + e.getMessage());
        }

        if (regionMap.isEmpty()) {
            throw new InvalidDataException("No records found for country: " + target);
        }

        this.areas.clear();
        this.areas.addAll(regionMap.values());
        this.loadedCountry = this.areas.get(0).getCountryName();
    }

    private String[] parseCsvLine(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == ',' && !inQuotes) {
                tokens.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        tokens.add(current.toString());
        return tokens.toArray(new String[0]);
    }

    public String getLoadedCountry() {
        return loadedCountry;
    }

    public List<MonitoredArea> getAreas() {
        return Collections.unmodifiableList(areas);
    }

    public void addArea(MonitoredArea area) throws InvalidDataException {
        if (area == null) {
            throw new InvalidDataException("Cannot add a null area.");
        }
        if (areas.contains(area)) {
            throw new InvalidDataException("Area with ID " + area.getAreaId() + " already exists.");
        }
        areas.add(area);
    }

    public List<MonitoredArea> searchByRegion(String keyword) {
        List<MonitoredArea> results = new ArrayList<>();
        if (keyword == null || keyword.isBlank()) {
            return results;
        }
        String lower = keyword.trim().toLowerCase();
        for (MonitoredArea area : areas) {
            if (area.getRegionName().toLowerCase().contains(lower)
                    || area.getAreaId().toLowerCase().contains(lower)) {
                results.add(area);
            }
        }
        return results;
    }

    public MonitoredArea findByRegionExact(String regionName) throws InvalidDataException {
        if (regionName == null || regionName.isBlank()) {
            throw new InvalidDataException("Region name cannot be empty.");
        }
        String target = regionName.trim();
        for (MonitoredArea area : areas) {
            if (area.getRegionName().equalsIgnoreCase(target) || area.getAreaId().equalsIgnoreCase(target)) {
                return area;
            }
        }
        throw new InvalidDataException("Region not found: " + target);
    }

    public void editForestClimate(String regionName, double tempC, double humidityPct,
                                  double dryness) throws InvalidDataException {
        MonitoredArea area = findByRegionExact(regionName);
        if (!(area instanceof ForestZone)) {
            throw new InvalidDataException("Region " + regionName + " is not a ForestZone.");
        }
        ForestZone zone = (ForestZone) area;
        zone.setTemperatureC(tempC);
        zone.setHumidityPct(humidityPct);
        zone.setVegetationDryness(dryness);
    }

    public ReforestationZone convertToReforestation(String regionName, String species,
                                                    int planted, int survived, int year) throws InvalidDataException {
        MonitoredArea existing = findByRegionExact(regionName);
        int index = areas.indexOf(existing);
        ReforestationZone reforested = new ReforestationZone(existing, species, planted, survived, year);
        areas.set(index, reforested);
        return reforested;
    }

    public boolean deleteArea(String regionName) throws InvalidDataException {
        MonitoredArea area = findByRegionExact(regionName);
        return areas.remove(area);
    }

    public List<MonitoredArea> getCriticalAlerts() {
        List<MonitoredArea> alerts = new ArrayList<>();
        for (MonitoredArea area : areas) {
            if (area.requiresAlert()) {
                alerts.add(area);
            }
        }
        return alerts;
    }

    public Map<Integer, Double> getYearlyTotals() {
        Map<Integer, Double> totals = new TreeMap<>();
        for (MonitoredArea area : areas) {
            for (Map.Entry<Integer, Double> entry : area.getYearlyBurnedHa().entrySet()) {
                int year = entry.getKey();
                totals.put(year, totals.getOrDefault(year, 0.0) + entry.getValue());
            }
        }
        return totals;
    }

    public Map<String, Double> getLandCoverTotals() {
        Map<String, Double> totals = new LinkedHashMap<>();
        double forest = 0.0;
        double savannas = 0.0;
        double shrublands = 0.0;
        double croplands = 0.0;
        double other = 0.0;

        for (MonitoredArea area : areas) {
            forest += area.getForestBurnedHa();
            savannas += area.getSavannasBurnedHa();
            shrublands += area.getShrublandsBurnedHa();
            croplands += area.getCroplandsBurnedHa();
            other += area.getOtherBurnedHa();
        }

        totals.put("Forest", forest);
        totals.put("Savannas", savannas);
        totals.put("Shrublands", shrublands);
        totals.put("Croplands", croplands);
        totals.put("Other", other);
        return totals;
    }

    public int getReforestationCount() {
        int count = 0;
        for (MonitoredArea area : areas) {
            if (area instanceof ReforestationZone) {
                count++;
            }
        }
        return count;
    }

    public double getAverageSurvivalRate() {
        double sum = 0.0;
        int count = 0;
        for (MonitoredArea area : areas) {
            if (area instanceof ReforestationZone) {
                sum += ((ReforestationZone) area).calculateSurvivalRate();
                count++;
            }
        }
        return count == 0 ? 0.0 : sum / count;
    }

    public void saveSummaryCsv(String outputPath) throws IOException {
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(outputPath))) {
            writer.write("area_id,region,country,zone_type,total_burned_ha,risk_score,risk_level,alert,details");
            writer.newLine();
            for (MonitoredArea area : areas) {
                String details;
                if (area instanceof ForestZone) {
                    ForestZone fz = (ForestZone) area;
                    details = String.format("Temp=%.1fC;Hum=%.1f%%;Dry=%.1f",
                            fz.getTemperatureC(), fz.getHumidityPct(), fz.getVegetationDryness());
                } else if (area instanceof ReforestationZone) {
                    ReforestationZone rz = (ReforestationZone) area;
                    details = String.format("Species=%s;Planted=%d;Survived=%d;Survival=%.1f%%",
                            rz.getTreeSpecies(), rz.getTreesPlanted(), rz.getTreesSurvived(), rz.calculateSurvivalRate());
                } else {
                    details = "N/A";
                }
                writer.write(String.format("%s,%s,%s,%s,%.2f,%.2f,%s,%b,%s",
                        area.getAreaId(),
                        area.getRegionName().replace(",", " "),
                        area.getCountryName().replace(",", " "),
                        area.getZoneType(),
                        area.getTotalBurnedArea(),
                        area.calculateRiskScore(),
                        area.getRiskLevel(),
                        area.requiresAlert(),
                        details));
                writer.newLine();
            }
        }
    }
}