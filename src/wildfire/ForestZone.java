package wildfire;

public class ForestZone extends MonitoredArea {

    private double temperatureC;
    private double humidityPct;
    private double vegetationDryness;

    public ForestZone(String areaId, String regionName, String countryName,
                      double temperatureC, double humidityPct, double vegetationDryness) throws InvalidDataException {
        super(areaId, regionName, countryName);
        setTemperatureC(temperatureC);
        setHumidityPct(humidityPct);
        setVegetationDryness(vegetationDryness);
    }

    public ForestZone(String areaId, String regionName, String countryName) throws InvalidDataException {
        this(areaId, regionName, countryName, 22.0, 50.0, 3.5);
    }

    public double getTemperatureC() {
        return temperatureC;
    }

    public void setTemperatureC(double temperatureC) throws InvalidDataException {
        if (temperatureC < -50.0 || temperatureC > 65.0) {
            throw new InvalidDataException("Temperature must be between -50.0 and 65.0 C.");
        }
        this.temperatureC = temperatureC;
    }

    public double getHumidityPct() {
        return humidityPct;
    }

    public void setHumidityPct(double humidityPct) throws InvalidDataException {
        if (humidityPct < 0.0 || humidityPct > 100.0) {
            throw new InvalidDataException("Humidity must be between 0.0 and 100.0%.");
        }
        this.humidityPct = humidityPct;
    }

    public double getVegetationDryness() {
        return vegetationDryness;
    }

    public void setVegetationDryness(double vegetationDryness) throws InvalidDataException {
        if (vegetationDryness < 0.0 || vegetationDryness > 10.0) {
            throw new InvalidDataException("Vegetation dryness must be between 0.0 and 10.0.");
        }
        this.vegetationDryness = vegetationDryness;
    }

    @Override
    public double calculateRiskScore() {
        double h = calculateHistoricalIntensity();
        double tNorm = clamp(((temperatureC - 10.0) / 35.0) * 100.0);
        double score = (0.35 * h) + (0.25 * tNorm) + (0.20 * (100.0 - humidityPct)) + (0.20 * (10.0 * vegetationDryness));
        return clamp(score);
    }

    @Override
    public String getZoneType() {
        return "Forest Zone";
    }

    @Override
    public String getSummary() {
        return String.format(
                "%s (%s) | Type: %s | Burned: %.2f ha | Temp: %.1f C, Humidity: %.1f%%, Dryness: %.1f/10 | Risk: %.1f (%s) | Alert: %s",
                getRegionName(), getAreaId(), getZoneType(), getTotalBurnedArea(),
                temperatureC, humidityPct, vegetationDryness,
                calculateRiskScore(), getRiskLevel(), requiresAlert() ? "ACTIVE" : "NONE");
    }
}