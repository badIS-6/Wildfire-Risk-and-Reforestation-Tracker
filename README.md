<p align="center">
  <img width="1100" height="400" src="https://github.com/user-attachments/assets/940a54b1-9493-44da-8601-958685286107" />
</p>

# Wildfire Risk & Reforestation Tracker

A zero-dependency Java SE command-line application for monitoring regional wildfire risk, triggering automated alerts, tracking post-fire reforestation campaigns, and generating visual PDF and CSV reports from satellite burned-area records.

---

## Overview & Purpose

Raw satellite burned-area datasets provide historical fire footprints but lack operational risk scoring, climate sensitivity, automated alert thresholds, and post-fire recovery tracking. This application bridges that gap for forestry departments, environmental NGOs, and geomatics or ecology analysts by combining historical satellite fire data with daily climate inputs and reforestation campaign records.

---

## Key Features

- **Streamed CSV Ingestion:** Streams and filters `1,039,680` monthly records by country name or ISO3 code (`gid_0`) and aggregates historical burned area by administrative unit (`gid_1`) using a `LinkedHashMap` and `TreeMap<Integer, Double>`.
- **Dynamic Wildfire Risk Scoring:** Evaluates risk (`LOW`, `MODERATE`, `HIGH`, `EXTREME`) and flags automated alerts (`HIGH` or `EXTREME`) using a logarithmic historical fire intensity index alongside daily climate metrics (`temperatureC`, `humidityPct`, `vegetationDryness`) for active forest zones or sapling survival rates for reforestation zones.
- **Reforestation Campaign Tracking:** Converts monitored regions into `ReforestationZone` instances to record tree species, planting year, planted tree count, and surviving tree count, computing survival percentage and recovery risk.
- **Interactive CRUD & Search:** Supports listing all monitored zones, searching by region name or ID, updating climate parameters, converting zones to reforestation campaigns, adding custom zones, and deleting zones via a console menu.
- **Zero-Library PDF & CSV Export:** Renders a two-page PDF 1.4 report—including a `Graphics2D` spatial risk cartogram, 2002–2025 annual burned-area bar chart, land-cover breakdown chart, alert and reforestation summary table, and source/author block—and writes a companion summary CSV file.


## Data Sources & Assets

The application reads exclusively from the `data/` directory:

- **Wildfire Burned Area Dataset (`data/MCD64A1_burned_area_full_dataset_2002_2025.csv`):** Global monthly burned-area dataset covering 2002–2025 across 228 countries and 3610 administrative regions, sourced from the **Global Wildfire Information System (GWIS)** (https://gwis.jrc.ec.europa.eu).

## Project File Structure (IDE)

```text
WildfireTracker/
├── data/
│   ├── MCD64A1_burned_area_full_dataset_2002_2025.csv
├── output/
│   ├── Wildfire_Report_<Country>_<Analyst>.pdf
│   └── Wildfire_Summary_<Country>.csv
└── src/
    └── wildfire/
        ├── RiskAssessable.java          # Interface defining risk score, level & alert methods
        ├── InvalidDataException.java    # Checked exception for domain and input validation
        ├── MonitoredArea.java           # Abstract superclass holding shared area & fire history data
        ├── ForestZone.java              # Subclass for active forest zones & climate metrics
        ├── ReforestationZone.java       # Subclass for post-fire planting & survival tracking
        ├── DatasetManager.java          # CSV streaming loader, CRUD manager & statistics
        ├── PdfReportGenerator.java      # Pure-Java Graphics2D charts/cartogram & PDF 1.4 writer
        └── Main.java                    # Interactive CLI loop, Scanner input & exception handling

```
## Object-Oriented Design Summary

* **`RiskAssessable` & `MonitoredArea`:** `RiskAssessable` defines the risk evaluation and alert contract (`calculateRiskScore()`, `getRiskLevel()`, `requiresAlert()`), while `MonitoredArea` encapsulates shared attributes (`areaId`, `regionName`, `countryName`, land-cover burned areas, and `yearlyBurnedHa`) and implements common risk-level and alert logic.


* **`ForestZone` & `ReforestationZone`:** Both extend `MonitoredArea` and override `calculateRiskScore()`, `getZoneType()`, and `getSummary()` so a polymorphic `List<MonitoredArea>` can evaluate active climate risk and reforestation recovery risk uniformly.


* **`InvalidDataException` & Encapsulation:** Fields are kept `private` with validated mutators that throw `InvalidDataException` on out-of-range values (such as negative burned areas, invalid humidity or dryness bounds, or surviving trees exceeding planted trees).

* **Zero External Dependencies:** Built purely on standard Java SE (`java.io`, `java.util`, `java.awt`, `javax.imageio`) without external JARs or build tools.



## Application Versions

This project provides three independent implementations of the Wildfire Risk and Reforestation Tracker: 

- an **IDE version**
  
- two **browser-based web versions**.

Both use the same source dataset and implement the same main monitoring concepts, but differ in architecture, execution, and user interface.

### 1. Java IDE Version

The original implementation is a Java SE console application, designed to run locally through an IDE such as IntelliJ IDEA, Eclipse, or NetBeans.

1- **User Input:** Log in user credentials and enter Tunisia (TUN) as target country.

2- **Climate Update:** Edit daily climate metrics for a region (i.e., Jendouba → 42°C, 15% humidity, 9.0 dryness).

3- **Reforestation:** Convert a burned region into a ReforestationZone by choosing a survived tree species (i.e., Pine).

4- **PDF & CSV Export:** Generate the 2-page visual PDF report and a data summary.

**Main components:**
- `Main.java`: Console interface and application workflow.
- `DatasetManager.java`: Dataset loading, aggregation, searching, and data management.
- `MonitoredArea.java`, `ForestZone.java`, and `ReforestationZone.java`: Core domain model and risk assessment.
- `RiskAssessable.java`: Interface defining the risk assessment contract.
- `PdfReportGenerator.java`: PDF report generation.

### 2. GitHub-based Version

The second implementation provides a graphical interface accessible through a web browser. It uses **HTML, CSS, and JavaScript** and does not require Java or Maven to run.
Link: https://badis-6.github.io/Wildfire-Risk-and-Reforestation-Tracker/

### 4. Java REST API and Maven Backend

The repository also includes a Spring Boot backend extension, configured through `pom.xml`.

The API provides a REST interface around the original Java classes. It exposes endpoints for dashboard statistics, monitored zones, alerts, climate updates, reforestation management, and report exports.

Additional backend classes are located in `src/wildfire/api/`:

- `ApiApplication.java`: Spring Boot application entry point.
- `WildfireService.java`: Connects the REST API to the existing `DatasetManager` and domain classes.
- `WildfireController.java`: Defines the HTTP endpoints.

The backend can be built using Maven and started locally:

```
mvn clean package
mvn spring-boot:run
```

**Important:** This REST API is a separate backend component. The current browser implementation processes its data independently and does not depend on these API endpoints.

####  Setup Script and Build Directory

- `setup_wildfire_web.sh`: Automates the local setup of the Spring Boot backend. It checks the required project files and software, creates a backup, generates the Maven configuration and API classes, and builds the application.
- `target/`: Maven-generated build directory. It contains compiled Java classes, packaged application files, and other build outputs. It is generated by Maven and is not a source-code directory.
- `pom.xml`: Defines the Maven project, Java version, Spring Boot dependency, and build configuration.
- `output/`: Stores generated reports and exported results.

The setup script is intended to prepare the local Java backend, and accessed through http://localhost:8000. 


## Example Output:
**Example Target Country:** USA 

One PDF report includes:

- a risk cartogram
- 2002–2025 trend chart
- land-cover breakdown
- alert table

<img width="682" height="967" alt="image" src="https://github.com/user-attachments/assets/4b569070-82a1-4e8e-bb3a-afc980f98cda" />
<img width="682" height="967" alt="image" src="https://github.com/user-attachments/assets/fc0fbb62-69ef-4ef7-ad99-bf848d8eb776" />


## Challenges
- **Large Dataset & Skew:** Streaming `1,039,680` rows requires country-level filtering and aggregation by `gid_1`; roughly `76.99%` of rows have zero burned area while severe fire events create heavy right-skew, addressed via logarithmic intensity scaling.

- **No Vector Polygons:** The CSV contains administrative names and codes without GeoJSON or Shapefile geometries, so spatial visualization is rendered as a risk cartogram grid rather than true geographic boundaries.

- **Manual Climate Input:** Daily climate parameters are entered interactively rather than retrieved from a live meteorological API.

## Potential Improvements
- Integrating GeoTools/Shapefile boundaries for true geographic output.
- Connecting to a meteorological API (e.g., Open-Meteo) for automated daily climate input.

---

## Authors
- **Badis Zammouri** — `badiszammouri2007@gmail.com`

- **Mohamed Chandoul** — `mohamedchandoul71@gmail.com`
