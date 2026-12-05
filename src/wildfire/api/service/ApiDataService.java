package wildfire.api.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import wildfire.DatasetManager;
import wildfire.ForestZone;
import wildfire.InvalidDataException;
import wildfire.MonitoredArea;
import wildfire.PdfReportGenerator;
import wildfire.ReforestationZone;
import wildfire.api.dto.DashboardResponse;
import wildfire.api.dto.DatasetStatusResponse;
import wildfire.api.dto.ZoneResponse;

/**
 * Application boundary around the original domain layer.
 * All risk calculations and dataset statistics remain in DatasetManager,
 * ForestZone, ReforestationZone and MonitoredArea.
 */
@Service
public class ApiDataService {

    private static final Logger log = LoggerFactory.getLogger(ApiDataService.class);

    @Value("${wildfire.data.csv}")
    private String configuredCsvPath;

    @Value("${wildfire.data.zip}")
    private String configuredZipPath;

    @Value("${wildfire.data.country}")
    private String defaultCountry;

    private DatasetManager manager = new DatasetManager();
    private final PdfReportGenerator pdfReportGenerator = new PdfReportGenerator();
    private Path extractedCsv;
    private String sourceFile = "";
    private String loadMessage = "Dataset has not been loaded.";
    private boolean loaded;

    @PostConstruct
    public void initialize() {
        try {
            loadCountry(defaultCountry);
            log.info("Loaded {} regions for {}", manager.getAreas().size(), manager.getLoadedCountry());
        } catch (Exception exception) {
            loaded = false;
            loadMessage = exception.getMessage();
            log.warn("Automatic dataset loading failed: {}. The API will start; load a dataset using POST /api/v1/dataset/load.",
                    exception.getMessage());
        }
    }

    @PreDestroy
    public void cleanUp() {
        if (extractedCsv != null) {
            try {
                Files.deleteIfExists(extractedCsv);
            } catch (IOException exception) {
                log.debug("Could not remove temporary extracted dataset: {}", exception.getMessage());
            }
        }
    }

    public synchronized DatasetStatusResponse getStatus() {
        return new DatasetStatusResponse(
                loaded,
                loaded ? manager.getLoadedCountry() : "",
                loaded ? manager.getAreas().size() : 0,
                sourceFile,
                loadMessage);
    }

    public synchronized DatasetStatusResponse loadCountry(String country) throws IOException, InvalidDataException {
        if (country == null || country.isBlank()) {
            throw new InvalidDataException("Country filter cannot be empty.");
        }

        Path csv = resolveCsvFile();
        DatasetManager candidate = new DatasetManager();
        candidate.loadCountryFromCsv(csv.toString(), country.trim());

        this.manager = candidate;
        Path configuredCsv = Path.of(configuredCsvPath);
        this.sourceFile = Files.isRegularFile(configuredCsv)
                ? configuredCsv.getFileName().toString()
                : Path.of(configuredZipPath).getFileName() + " (embedded CSV)";
        this.loaded = true;
        this.loadMessage = "Dataset loaded successfully.";
        return getStatus();
    }

    private Path resolveCsvFile() throws IOException {
        Path csv = Path.of(configuredCsvPath);
        if (Files.isRegularFile(csv)) {
            return csv;
        }

        Path zipPath = Path.of(configuredZipPath);
        if (!Files.isRegularFile(zipPath)) {
            throw new IOException("Dataset not found. Expected CSV at '" + csv + "' or ZIP at '" + zipPath + "'.");
        }

        try (ZipFile zipFile = new ZipFile(zipPath.toFile())) {
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            ZipEntry csvEntry = null;
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (!entry.isDirectory() && entry.getName().toLowerCase().endsWith(".csv")) {
                    csvEntry = entry;
                    if (entry.getName().toLowerCase().contains("mcd64a1")) {
                        break;
                    }
                }
            }

            if (csvEntry == null) {
                throw new IOException("The dataset ZIP does not contain a CSV file: " + zipPath);
            }

            Path tempCsv = Files.createTempFile("wildfire-dataset-", ".csv");
            try (InputStream input = zipFile.getInputStream(csvEntry)) {
                Files.copy(input, tempCsv, StandardCopyOption.REPLACE_EXISTING);
            }
            if (extractedCsv != null) {
                Files.deleteIfExists(extractedCsv);
            }
            extractedCsv = tempCsv;
            return tempCsv;
        }
    }

    public synchronized List<ZoneResponse> getAllZones() {
        ensureLoaded();
        return manager.getAreas().stream().map(this::toResponse).toList();
    }

    public synchronized ZoneResponse getZone(String key) throws InvalidDataException {
        ensureLoaded();
        return toResponse(manager.findByRegionExact(key));
    }

    public synchronized List<ZoneResponse> searchZones(String query) {
        ensureLoaded();
        return manager.searchByRegion(query).stream().map(this::toResponse).toList();
    }

    public synchronized ZoneResponse createForestZone(
            String areaId, String regionName, double temperatureC,
            double humidityPct, double vegetationDryness) throws InvalidDataException {
        ensureLoaded();
        ForestZone zone = new ForestZone(areaId, regionName, manager.getLoadedCountry(),
                temperatureC, humidityPct, vegetationDryness);
        manager.addArea(zone);
        return toResponse(zone);
    }

    public synchronized ZoneResponse updateClimate(
            String region, double temperatureC, double humidityPct,
            double vegetationDryness) throws InvalidDataException {
        ensureLoaded();
        manager.editForestClimate(region, temperatureC, humidityPct, vegetationDryness);
        return toResponse(manager.findByRegionExact(region));
    }

    public synchronized ZoneResponse recordReforestation(
            String region, String species, int planted, int survived, int year) throws InvalidDataException {
        ensureLoaded();
        ReforestationZone zone = manager.convertToReforestation(region, species, planted, survived, year);
        return toResponse(zone);
    }

    public synchronized void deleteZone(String key) throws InvalidDataException {
        ensureLoaded();
        manager.deleteArea(key);
    }

    public synchronized List<ZoneResponse> getAlerts() {
        ensureLoaded();
        return manager.getCriticalAlerts().stream().map(this::toResponse).toList();
    }

    public synchronized DashboardResponse getDashboard() {
        ensureLoaded();
        Map<String, Integer> riskDistribution = new LinkedHashMap<>();
        riskDistribution.put("LOW", 0);
        riskDistribution.put("MODERATE", 0);
        riskDistribution.put("HIGH", 0);
        riskDistribution.put("EXTREME", 0);

        double totalBurned = 0.0;
        for (MonitoredArea area : manager.getAreas()) {
            totalBurned += area.getTotalBurnedArea();
            riskDistribution.compute(area.getRiskLevel(), (key, value) -> value == null ? 1 : value + 1);
        }

        return new DashboardResponse(
                manager.getLoadedCountry(),
                manager.getAreas().size(),
                manager.getCriticalAlerts().size(),
                totalBurned,
                manager.getReforestationCount(),
                manager.getAverageSurvivalRate(),
                riskDistribution,
                manager.getYearlyTotals(),
                manager.getLandCoverTotals());
    }

    public synchronized Map<Integer, Double> getYearlyTotals() {
        ensureLoaded();
        return manager.getYearlyTotals();
    }

    public synchronized Map<String, Double> getLandCoverTotals() {
        ensureLoaded();
        return manager.getLandCoverTotals();
    }

    public synchronized byte[] exportSummaryCsv() throws IOException {
        ensureLoaded();
        Path tempFile = Files.createTempFile("wildfire-summary-", ".csv");
        try {
            manager.saveSummaryCsv(tempFile.toString());
            return Files.readAllBytes(tempFile);
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    public synchronized byte[] exportPdf(String analystName, String organization) throws IOException {
        ensureLoaded();
        if (analystName == null || analystName.isBlank()) {
            throw new IllegalArgumentException("analystName is required.");
        }
        if (organization == null || organization.isBlank()) {
            throw new IllegalArgumentException("organization is required.");
        }

        Path tempFile = Files.createTempFile("wildfire-report-", ".pdf");
        try {
            pdfReportGenerator.generateReport(manager, analystName.trim(), organization.trim(), tempFile.toString());
            return Files.readAllBytes(tempFile);
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    private ZoneResponse toResponse(MonitoredArea area) {
        Double temperature = null;
        Double humidity = null;
        Double dryness = null;
        String species = null;
        Integer planted = null;
        Integer survived = null;
        Integer plantingYear = null;
        Double survivalRate = null;

        if (area instanceof ForestZone forest) {
            temperature = forest.getTemperatureC();
            humidity = forest.getHumidityPct();
            dryness = forest.getVegetationDryness();
        } else if (area instanceof ReforestationZone reforestation) {
            species = reforestation.getTreeSpecies();
            planted = reforestation.getTreesPlanted();
            survived = reforestation.getTreesSurvived();
            plantingYear = reforestation.getPlantingYear();
            survivalRate = reforestation.calculateSurvivalRate();
        }

        return new ZoneResponse(
                area.getAreaId(),
                area.getRegionName(),
                area.getCountryName(),
                area.getZoneType(),
                area.getTotalBurnedArea(),
                area.calculateRiskScore(),
                area.getRiskLevel(),
                area.requiresAlert(),
                area.getSummary(),
                area.getYearlyBurnedHa(),
                temperature,
                humidity,
                dryness,
                species,
                planted,
                survived,
                plantingYear,
                survivalRate);
    }

    private void ensureLoaded() {
        if (!loaded) {
            throw new IllegalStateException("No dataset is loaded. Use POST /api/v1/dataset/load with a country name or ISO3 code.");
        }
    }
}
