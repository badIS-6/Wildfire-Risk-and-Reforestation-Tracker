package wildfire;

public class ReforestationZone extends MonitoredArea {

    private String treeSpecies;
    private int treesPlanted;
    private int treesSurvived;
    private int plantingYear;

    public ReforestationZone(String areaId, String regionName, String countryName,
                             String treeSpecies, int treesPlanted, int treesSurvived,
                             int plantingYear) throws InvalidDataException {
        super(areaId, regionName, countryName);
        setTreeSpecies(treeSpecies);
        setTreesPlanted(treesPlanted);
        setTreesSurvived(treesSurvived);
        setPlantingYear(plantingYear);
    }

    public ReforestationZone(MonitoredArea baseArea, String treeSpecies, int treesPlanted,
                             int treesSurvived, int plantingYear) throws InvalidDataException {
        super(baseArea);
        setTreeSpecies(treeSpecies);
        setTreesPlanted(treesPlanted);
        setTreesSurvived(treesSurvived);
        setPlantingYear(plantingYear);
    }

    public String getTreeSpecies() {
        return treeSpecies;
    }

    public void setTreeSpecies(String treeSpecies) throws InvalidDataException {
        if (treeSpecies == null || treeSpecies.isBlank()) {
            throw new InvalidDataException("Tree species cannot be empty.");
        }
        this.treeSpecies = treeSpecies.trim();
    }

    public int getTreesPlanted() {
        return treesPlanted;
    }

    public void setTreesPlanted(int treesPlanted) throws InvalidDataException {
        if (treesPlanted <= 0) {
            throw new InvalidDataException("Trees planted must be greater than zero.");
        }
        if (treesPlanted < this.treesSurvived) {
            throw new InvalidDataException("Trees planted cannot be less than trees survived.");
        }
        this.treesPlanted = treesPlanted;
    }

    public int getTreesSurvived() {
        return treesSurvived;
    }

    public void setTreesSurvived(int treesSurvived) throws InvalidDataException {
        if (treesSurvived < 0 || treesSurvived > this.treesPlanted) {
            throw new InvalidDataException("Trees survived must be between 0 and trees planted (" + this.treesPlanted + ").");
        }
        this.treesSurvived = treesSurvived;
    }

    public int getPlantingYear() {
        return plantingYear;
    }

    public void setPlantingYear(int plantingYear) throws InvalidDataException {
        if (plantingYear < 2000 || plantingYear > 2100) {
            throw new InvalidDataException("Planting year must be between 2000 and 2100.");
        }
        this.plantingYear = plantingYear;
    }

    public double calculateSurvivalRate() {
        return ((double) treesSurvived / treesPlanted) * 100.0;
    }

    @Override
    public double calculateRiskScore() {
        double h = calculateHistoricalIntensity();
        double survivalRate = calculateSurvivalRate();
        double score = (0.50 * h) + (0.50 * (100.0 - survivalRate));
        return clamp(score);
    }

    @Override
    public String getZoneType() {
        return "Reforestation Zone";
    }

    @Override
    public String getSummary() {
        return String.format(
                "%s (%s) | Type: %s | Species: %s (%d) | Survival: %d/%d (%.1f%%) | Risk: %.1f (%s) | Alert: %s",
                getRegionName(), getAreaId(), getZoneType(), treeSpecies, plantingYear,
                treesSurvived, treesPlanted, calculateSurvivalRate(),
                calculateRiskScore(), getRiskLevel(), requiresAlert() ? "ACTIVE" : "NONE");
    }
}