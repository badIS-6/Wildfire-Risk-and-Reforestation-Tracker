#!/usr/bin/env bash
# Wildfire Tracker web-backend setup
# Run this script from anywhere. It:
#   1. Locates the WildfireTracker project.
#   2. Checks that the original Java files, CSV dataset, and frontend exist.
#   3. Creates a backup.
#   4. Adds a Maven/Spring Boot REST API around the existing Java classes.
#   5. Builds the application.
#
# It does NOT replace DatasetManager, ForestZone, ReforestationZone, or the CSV.
# After it finishes, start the Java backend and frontend using the commands
# printed at the end.

set -Eeuo pipefail

PROJECT="$HOME/Desktop/S5/Java OOD/Wildfire_Risk_and_Reforestation_Tracker/WildfireTracker"

echo "============================================================"
echo " Wildfire Risk & Reforestation Tracker - Web Setup"
echo "============================================================"

# Move to the actual project directory.
if [[ ! -d "$PROJECT" ]]; then
    echo "ERROR: Project directory not found:"
    echo "  $PROJECT"
    exit 1
fi
cd "$PROJECT"
echo "Project directory: $PWD"

# Confirm that the original Java project and frontend are in place.
required_files=(
    "src/wildfire/DatasetManager.java"
    "src/wildfire/MonitoredArea.java"
    "src/wildfire/ForestZone.java"
    "src/wildfire/ReforestationZone.java"
    "src/wildfire/InvalidDataException.java"
    "src/wildfire/PdfReportGenerator.java"
    "data/MCD64A1_burned_area_full_dataset_2002_2025.csv"
    "index.html"
    "app.js"
    "styles.css"
    "data-worker.js"
)

echo
echo "Checking project files..."
for file in "${required_files[@]}"; do
    if [[ ! -f "$file" ]]; then
        echo "ERROR: Required file is missing: $file"
        echo "No project files were changed."
        exit 1
    fi
    echo "  OK: $file"
done

# Check that Java and Maven are installed.
if ! command -v java >/dev/null 2>&1; then
    echo "ERROR: Java is not installed or is not on PATH."
    exit 1
fi
if ! command -v mvn >/dev/null 2>&1; then
    echo "ERROR: Maven is not installed or is not on PATH."
    exit 1
fi

echo
echo "Java version:"
java -version
echo
echo "Maven version:"
mvn -version

# Create a timestamped backup outside the project directory.
BACKUP="$HOME/Desktop/S5/WildfireTracker-backup-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$BACKUP"
cp -a src data index.html app.js styles.css data-worker.js "$BACKUP/"
echo
echo "Backup created at:"
echo "  $BACKUP"

# Create the Maven project configuration.
cat > pom.xml <<'POM_EOF'
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <groupId>wildfire</groupId>
    <artifactId>wildfire-tracker</artifactId>
    <version>1.0.0</version>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.4.12</version>
        <relativePath/>
    </parent>

    <properties>
        <java.version>17</java.version>
    </properties>

    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
    </dependencies>

    <build>
        <!-- The original Java source files are stored directly under src/. -->
        <sourceDirectory>src</sourceDirectory>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
POM_EOF

# Create the API package without moving the original Java source files.
mkdir -p src/wildfire/api

# Spring Boot entry point. It scans the wildfire package, including wildfire.api.
cat > src/wildfire/api/ApiApplication.java <<'JAVA_EOF'
package wildfire.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "wildfire")
public class ApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(ApiApplication.class, args);
    }
}
JAVA_EOF

# Service layer: loads the real CSV through the existing DatasetManager
# and converts the existing Java objects into JSON-friendly maps.
cat > src/wildfire/api/WildfireService.java <<'JAVA_EOF'
package wildfire.api;

import org.springframework.stereotype.Service;
import wildfire.*;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.util.*;

@Service
public class WildfireService {

    private static final String CSV_PATH =
        "data/MCD64A1_burned_area_full_dataset_2002_2025.csv";

    private final DatasetManager manager = new DatasetManager();

    // Load Tunisia automatically when the backend starts.
    @PostConstruct
    public void initialize() {
        try {
            manager.loadCountryFromCsv(CSV_PATH, "Tunisia");
        } catch (Exception first) {
            try {
                manager.loadCountryFromCsv(CSV_PATH, "TUN");
            } catch (Exception second) {
                System.err.println("Dataset not loaded automatically: " + second.getMessage());
            }
        }
    }

    public DatasetManager getManager() {
        return manager;
    }

    // Dashboard statistics are calculated by the original Java domain classes.
    public Map<String, Object> dashboard() {
        Map<String, Object> result = new LinkedHashMap<>();
        List<MonitoredArea> areas = manager.getAreas();

        double burned = areas.stream()
            .mapToDouble(MonitoredArea::getTotalBurnedArea).sum();

        result.put("country", manager.getLoadedCountry());
        result.put("totalZones", areas.size());
        result.put("totalBurnedArea", burned);
        result.put("criticalAlerts", manager.getCriticalAlerts().size());
        result.put("reforestationCount", manager.getReforestationCount());
        result.put("averageSurvivalRate", manager.getAverageSurvivalRate());
        result.put("yearlyTotals", manager.getYearlyTotals());
        result.put("landCoverTotals", manager.getLandCoverTotals());
        result.put("alerts", manager.getCriticalAlerts().stream()
            .map(this::zoneToMap).toList());

        return result;
    }

    public List<Map<String, Object>> zones() {
        return manager.getAreas().stream().map(this::zoneToMap).toList();
    }

    public List<Map<String, Object>> alerts() {
        return manager.getCriticalAlerts().stream().map(this::zoneToMap).toList();
    }

    public Map<String, Object> findZone(String id) throws InvalidDataException {
        return zoneToMap(manager.findByRegionExact(id));
    }

    // Include shared fields and the type-specific fields in each zone's JSON.
    public Map<String, Object> zoneToMap(MonitoredArea area) {
        Map<String, Object> m = new LinkedHashMap<>();

        m.put("id", area.getAreaId());
        m.put("areaId", area.getAreaId());
        m.put("region", area.getRegionName());
        m.put("regionName", area.getRegionName());
        m.put("country", area.getCountryName());
        m.put("zoneType", area.getZoneType());
        m.put("totalBurnedArea", area.getTotalBurnedArea());
        m.put("forestBurnedHa", area.getForestBurnedHa());
        m.put("savannasBurnedHa", area.getSavannasBurnedHa());
        m.put("shrublandsBurnedHa", area.getShrublandsBurnedHa());
        m.put("croplandsBurnedHa", area.getCroplandsBurnedHa());
        m.put("otherBurnedHa", area.getOtherBurnedHa());
        m.put("riskScore", area.calculateRiskScore());
        m.put("riskLevel", area.getRiskLevel());
        m.put("requiresAlert", area.requiresAlert());
        m.put("summary", area.getSummary());
        m.put("yearlyBurnedHa", area.getYearlyBurnedHa());

        if (area instanceof ForestZone f) {
            m.put("temperatureC", f.getTemperatureC());
            m.put("humidityPct", f.getHumidityPct());
            m.put("vegetationDryness", f.getVegetationDryness());
        }

        if (area instanceof ReforestationZone r) {
            m.put("treeSpecies", r.getTreeSpecies());
            m.put("treesPlanted", r.getTreesPlanted());
            m.put("treesSurvived", r.getTreesSurvived());
            m.put("plantingYear", r.getPlantingYear());
            m.put("survivalRate", r.calculateSurvivalRate());
        }

        return m;
    }

    public void loadCountry(String country) throws IOException, InvalidDataException {
        manager.loadCountryFromCsv(CSV_PATH, country);
    }

    public void updateClimate(String id, double temp, double humidity, double dryness)
            throws InvalidDataException {
        manager.editForestClimate(id, temp, humidity, dryness);
    }

    public ReforestationZone addReforestation(
            String id, String species, int planted, int survived, int year)
            throws InvalidDataException {
        return manager.convertToReforestation(id, species, planted, survived, year);
    }

    public ForestZone addZone(
            String id, String region, double temp, double humidity, double dryness)
            throws InvalidDataException {
        ForestZone zone = new ForestZone(
            id, region, manager.getLoadedCountry(), temp, humidity, dryness
        );
        manager.addArea(zone);
        return zone;
    }

    public boolean deleteZone(String id) throws InvalidDataException {
        return manager.deleteArea(id);
    }
}
JAVA_EOF

# REST endpoints consumed by the browser frontend.
cat > src/wildfire/api/WildfireController.java <<'JAVA_EOF'
package wildfire.api;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import wildfire.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class WildfireController {

    private final WildfireService service;

    public WildfireController(WildfireService service) {
        this.service = service;
    }

    private double number(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value == null) throw new IllegalArgumentException("Missing field: " + key);
        return Double.parseDouble(value.toString());
    }

    private int integer(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value == null) throw new IllegalArgumentException("Missing field: " + key);
        return Integer.parseInt(value.toString());
    }

    private String string(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value == null || value.toString().isBlank())
            throw new IllegalArgumentException("Missing field: " + key);
        return value.toString();
    }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        return service.dashboard();
    }

    @GetMapping("/zones")
    public List<Map<String, Object>> zones(
            @RequestParam(required = false) String search) {
        List<Map<String, Object>> all = service.zones();

        if (search == null || search.isBlank()) return all;

        String q = search.toLowerCase();
        return all.stream().filter(z ->
            z.get("region").toString().toLowerCase().contains(q)
            || z.get("id").toString().toLowerCase().contains(q)
        ).toList();
    }

    @GetMapping("/zones/{id}")
    public Map<String, Object> zone(@PathVariable String id)
            throws InvalidDataException {
        return service.findZone(id);
    }

    @GetMapping("/alerts")
    public List<Map<String, Object>> alerts() {
        return service.alerts();
    }

    @PostMapping("/dataset/load")
    public Map<String, Object> loadDataset(@RequestBody Map<String, Object> body)
            throws IOException, InvalidDataException {
        String country = string(body, "country");
        service.loadCountry(country);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("message", "Dataset loaded successfully");
        response.put("country", service.getManager().getLoadedCountry());
        response.put("totalZones", service.getManager().getAreas().size());
        return response;
    }

    @PatchMapping("/zones/{id}/climate")
    public Map<String, Object> updateClimate(
            @PathVariable String id,
            @RequestBody Map<String, Object> body) throws InvalidDataException {

        service.updateClimate(
            id,
            number(body, "temperatureC"),
            number(body, "humidityPct"),
            number(body, "vegetationDryness")
        );

        return service.findZone(id);
    }

    @PostMapping("/zones/{id}/reforestation")
    public Map<String, Object> reforestation(
            @PathVariable String id,
            @RequestBody Map<String, Object> body) throws InvalidDataException {

        ReforestationZone zone = service.addReforestation(
            id,
            string(body, "treeSpecies"),
            integer(body, "treesPlanted"),
            integer(body, "treesSurvived"),
            integer(body, "plantingYear")
        );

        return service.zoneToMap(zone);
    }

    @PostMapping("/zones")
    public Map<String, Object> addZone(@RequestBody Map<String, Object> body)
            throws InvalidDataException {

        ForestZone zone = service.addZone(
            string(body, "areaId"),
            string(body, "regionName"),
            number(body, "temperatureC"),
            number(body, "humidityPct"),
            number(body, "vegetationDryness")
        );

        return service.zoneToMap(zone);
    }

    @DeleteMapping("/zones/{id}")
    public Map<String, Object> deleteZone(@PathVariable String id)
            throws InvalidDataException {
        service.deleteZone(id);
        return Map.of("message", "Zone deleted", "id", id);
    }

    @GetMapping("/reports/summary.csv")
    public ResponseEntity<byte[]> summaryCsv() throws IOException {
        Path output = Paths.get("output", "Wildfire_Summary.csv");
        Files.createDirectories(output.getParent());
        service.getManager().saveSummaryCsv(output.toString());
        return download(output, "Wildfire_Summary.csv", "text/csv");
    }

    @GetMapping("/reports/pdf")
    public ResponseEntity<byte[]> reportPdf() throws IOException {
        Path output = Paths.get("output", "Wildfire_Report.pdf");
        Files.createDirectories(output.getParent());

        new PdfReportGenerator().generateReport(
            service.getManager(),
            "Wildfire Tracker Analyst",
            "Wildfire Risk & Reforestation Tracker",
            output.toString()
        );

        return download(output, "Wildfire_Report.pdf", "application/pdf");
    }

    private ResponseEntity<byte[]> download(Path path, String filename, String type)
            throws IOException {
        byte[] data = Files.readAllBytes(path);

        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + filename + "\"")
            .contentType(MediaType.parseMediaType(type))
            .body(data);
    }

    @ExceptionHandler(InvalidDataException.class)
    public ResponseEntity<Map<String, String>> invalidData(Exception e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalidInput(Exception e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IOException.class)
    public ResponseEntity<Map<String, String>> fileError(Exception e) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(Map.of("error", e.getMessage()));
    }
}
JAVA_EOF

echo
echo "============================================================"
echo " Building the Spring Boot application..."
echo "============================================================"

# Compile the original Java classes together with the new REST API.
mvn clean package

echo
echo "============================================================"
echo " BUILD COMPLETED"
echo "============================================================"
echo
echo "Start the Java backend in terminal 1:"
echo "  cd \"$PROJECT\""
echo "  mvn spring-boot:run"
echo
echo "Start the frontend in terminal 2:"
echo "  cd \"$PROJECT\""
echo "  python3 -m http.server 8000"
echo
echo "Then open this address in your browser:"
echo "  http://localhost:8000"
echo
echo "Test the backend separately at:"
echo "  http://localhost:8080/api/dashboard"
echo "  http://localhost:8080/api/zones"
echo
echo "Note: the backend API paths must match the requests in app.js."
echo "A successful Maven build does not by itself verify frontend integration."
