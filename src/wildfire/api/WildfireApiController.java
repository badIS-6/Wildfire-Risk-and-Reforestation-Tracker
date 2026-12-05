package wildfire.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import wildfire.InvalidDataException;
import wildfire.api.dto.CreateZoneRequest;
import wildfire.api.dto.DashboardResponse;
import wildfire.api.dto.DatasetStatusResponse;
import wildfire.api.dto.LoadDatasetRequest;
import wildfire.api.dto.ReforestationRequest;
import wildfire.api.dto.UpdateClimateRequest;
import wildfire.api.dto.ZoneResponse;
import wildfire.api.service.ApiDataService;

@RestController
@RequestMapping("/api/v1")
public class WildfireApiController {

    private final ApiDataService dataService;

    public WildfireApiController(ApiDataService dataService) {
        this.dataService = dataService;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        DatasetStatusResponse status = dataService.getStatus();
        return Map.of(
                "status", "UP",
                "service", "wildfire-risk-tracker-api",
                "datasetLoaded", status.loaded(),
                "country", status.country(),
                "regionCount", status.regionCount());
    }

    @GetMapping("/dataset/status")
    public DatasetStatusResponse datasetStatus() {
        return dataService.getStatus();
    }

    @PostMapping("/dataset/load")
    public DatasetStatusResponse loadDataset(@Valid @RequestBody LoadDatasetRequest request)
            throws IOException, InvalidDataException {
        return dataService.loadCountry(request.country());
    }

    @GetMapping("/dashboard")
    public DashboardResponse dashboard() {
        return dataService.getDashboard();
    }

    @GetMapping("/zones")
    public List<ZoneResponse> allZones() {
        return dataService.getAllZones();
    }

    @GetMapping("/zones/search")
    public List<ZoneResponse> searchZones(@RequestParam("q") String query) {
        return dataService.searchZones(query);
    }

    @GetMapping("/zones/{key}")
    public ZoneResponse getZone(@PathVariable String key) throws InvalidDataException {
        return dataService.getZone(key);
    }

    @PostMapping("/zones")
    public ResponseEntity<ZoneResponse> createZone(@Valid @RequestBody CreateZoneRequest request)
            throws InvalidDataException {
        ZoneResponse created = dataService.createForestZone(
                request.areaId(), request.regionName(), request.temperatureC(),
                request.humidityPct(), request.vegetationDryness());
        return ResponseEntity.status(201).body(created);
    }

    @PatchMapping("/zones/{key}/climate")
    public ZoneResponse updateClimate(
            @PathVariable String key,
            @Valid @RequestBody UpdateClimateRequest request) throws InvalidDataException {
        return dataService.updateClimate(key, request.temperatureC(),
                request.humidityPct(), request.vegetationDryness());
    }

    @PostMapping("/zones/{key}/reforestation")
    public ZoneResponse recordReforestation(
            @PathVariable String key,
            @Valid @RequestBody ReforestationRequest request) throws InvalidDataException {
        return dataService.recordReforestation(key, request.species(), request.treesPlanted(),
                request.treesSurvived(), request.plantingYear());
    }

    @DeleteMapping("/zones/{key}")
    public ResponseEntity<Void> deleteZone(@PathVariable String key) throws InvalidDataException {
        dataService.deleteZone(key);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/alerts")
    public List<ZoneResponse> alerts() {
        return dataService.getAlerts();
    }

    @GetMapping("/statistics/yearly")
    public Map<Integer, Double> yearlyStatistics() {
        return dataService.getYearlyTotals();
    }

    @GetMapping("/statistics/land-cover")
    public Map<String, Double> landCoverStatistics() {
        return dataService.getLandCoverTotals();
    }

    @GetMapping("/reports/summary.csv")
    public ResponseEntity<byte[]> downloadCsv() throws IOException {
        byte[] file = dataService.exportSummaryCsv();
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("wildfire-summary.csv").build().toString())
                .body(file);
    }

    @GetMapping("/reports/report.pdf")
    public ResponseEntity<byte[]> downloadPdf(
            @RequestParam(defaultValue = "Wildfire Tracker") String analystName,
            @RequestParam(defaultValue = "Environmental Analysis") String organization) throws IOException {
        byte[] file = dataService.exportPdf(analystName, organization);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("wildfire-report.pdf").build().toString())
                .body(file);
    }
}
