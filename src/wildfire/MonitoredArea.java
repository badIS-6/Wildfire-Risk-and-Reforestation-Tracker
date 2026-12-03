package wildfire;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public abstract class MonitoredArea implements RiskAssessable {

    private String areaId;
    private String regionName;
    private String countryName;
    private double forestBurnedHa;
    private double savannasBurnedHa;
    private double shrublandsBurnedHa;
    private double croplandsBurnedHa;
    private double otherBurnedHa;
    private Map<Integer, Double> yearlyBurnedHa;

    public MonitoredArea(String areaId, String regionName, String countryName) throws InvalidDataException {
        setAreaId(areaId);
        setRegionName(regionName);
        setCountryName(countryName);
        this.yearlyBurnedHa = new TreeMap<>();
    }

    public MonitoredArea(MonitoredArea other) {
        this.areaId = other.areaId;
        this.regionName = other.regionName;
        this.countryName = other.countryName;
        this.forestBurnedHa = other.forestBurnedHa;
        this.savannasBurnedHa = other.savannasBurnedHa;
        this.shrublandsBurnedHa = other.shrublandsBurnedHa;
        this.croplandsBurnedHa = other.croplandsBurnedHa;
        this.otherBurnedHa = other.otherBurnedHa;
        this.yearlyBurnedHa = new TreeMap<>(other.yearlyBurnedHa);
    }

    public void setAreaId(String areaId) throws InvalidDataException {
        if (areaId == null || areaId.isBlank()) {
            throw new InvalidDataException("Area ID cannot be empty.");
        }
        this.areaId = areaId.trim();
    }

    public void setRegionName(String regionName) throws InvalidDataException {
        if (regionName == null || regionName.isBlank()) {
            throw new InvalidDataException("Region name cannot be empty.");
        }
        this.regionName = regionName.trim();
    }

    public void setCountryName(String countryName) throws InvalidDataException {
        if (countryName == null || countryName.isBlank()) {
            throw new InvalidDataException("Country name cannot be empty.");
        }
        this.countryName = countryName.trim();
    }

    public void addYearlyRecord(int year, double forest, double savannas,
                                double shrublands, double croplands, double other) throws InvalidDataException {
        if (year < 2000 || year > 2100) {
            throw new InvalidDataException("Invalid year: " + year);
        }
        if (forest < 0 || savannas < 0 || shrublands < 0 || croplands < 0 || other < 0) {
            throw new InvalidDataException("Burned area values cannot be negative.");
        }
        this.forestBurnedHa += forest;
        this.savannasBurnedHa += savannas;
        this.shrublandsBurnedHa += shrublands;
        this.croplandsBurnedHa += croplands;
        this.otherBurnedHa += other;

        double rowTotal = forest + savannas + shrublands + croplands + other;
        this.yearlyBurnedHa.put(year, this.yearlyBurnedHa.getOrDefault(year, 0.0) + rowTotal);
    }

    public String getAreaId() {
        return areaId;
    }

    public String getRegionName() {
        return regionName;
    }

    public String getCountryName() {
        return countryName;
    }

    public double getForestBurnedHa() {
        return forestBurnedHa;
    }

    public double getSavannasBurnedHa() {
        return savannasBurnedHa;
    }

    public double getShrublandsBurnedHa() {
        return shrublandsBurnedHa;
    }

    public double getCroplandsBurnedHa() {
        return croplandsBurnedHa;
    }

    public double getOtherBurnedHa() {
        return otherBurnedHa;
    }

    public Map<Integer, Double> getYearlyBurnedHa() {
        return Collections.unmodifiableMap(yearlyBurnedHa);
    }

    public double getTotalBurnedArea() {
        return forestBurnedHa + savannasBurnedHa + shrublandsBurnedHa + croplandsBurnedHa + otherBurnedHa;
    }

    protected double calculateHistoricalIntensity() {
        return Math.min(100.0, 15.0 * Math.log(1.0 + getTotalBurnedArea()));
    }

    protected static double clamp(double value) {
        return Math.max(0.0, Math.min(100.0, value));
    }

    @Override
    public String getRiskLevel() {
        double score = calculateRiskScore();
        if (score >= EXTREME_THRESHOLD) {
            return "EXTREME";
        } else if (score >= HIGH_THRESHOLD) {
            return "HIGH";
        } else if (score >= MODERATE_THRESHOLD) {
            return "MODERATE";
        } else {
            return "LOW";
        }
    }

    @Override
    public boolean requiresAlert() {
        return calculateRiskScore() >= HIGH_THRESHOLD;
    }

    public abstract String getZoneType();

    public abstract String getSummary();

    @Override
    public String toString() {
        return String.format("[%s] %s (%s) | Burned: %.2f ha | Risk: %.1f (%s)",
                getZoneType(), regionName, areaId, getTotalBurnedArea(), calculateRiskScore(), getRiskLevel());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || !(o instanceof MonitoredArea)) {
            return false;
        }
        MonitoredArea that = (MonitoredArea) o;
        return Objects.equals(areaId, that.areaId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(areaId);
    }
}