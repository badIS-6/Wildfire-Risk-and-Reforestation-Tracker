 <p align="center">
  <img width="1100" height="400" src="https://github.com/user-attachments/assets/940a54b1-9493-44da-8601-958685286107" />
</p>

# Wildfire Risk & Reforestation Tracker

A Java-based wildfire monitoring and reforestation management application. It processes historical satellite burned-area records, assesses regional wildfire risk, generates alerts, tracks post-fire recovery, and produces PDF and CSV reports.

The project includes an original Java command-line application and a browser-based version. An additional Spring Boot REST API is provided as a separate backend extension.

---

## Overview & Purpose

Historical satellite datasets document burned areas but do not directly provide operational risk assessments or reforestation tracking.

This project transforms historical fire records into regional indicators and combines them with climate inputs and recovery data to support environmental monitoring, forestry management, and ecological analysis.

---

## Key Features

- **CSV Data Processing:** Streams and filters 1,039,680 monthly records by country name or ISO3 code (`gid_0`). Aggregates burned area by administrative region (`gid_1`) using `LinkedHashMap` and `TreeMap<Integer, Double>`.
- **Wildfire Risk Assessment:** Classifies risk into `LOW`, `MODERATE`, `HIGH`, and `EXTREME` levels. Uses historical fire intensity and climate indicators, including temperature, humidity, and vegetation dryness.
- **Automated Alerts:** Flags zones classified as `HIGH` or `EXTREME` risk.
- **Reforestation Tracking:** Converts monitored regions into `ReforestationZone` objects and records tree species, planting year, planted trees, and surviving trees.
- **Search and Data Management:** Supports listing, searching, adding, editing, and deleting monitored areas, as well as updating climate conditions and managing reforestation campaigns.
- **PDF and CSV Reports:** Generates a visual two-page PDF report and a companion CSV summary without requiring external PDF libraries in the original Java implementation.

---

## Data Sources & Assets

The application uses the dataset stored in the `data/` directory:

**Wildfire Burned Area Dataset**

`data/MCD64A1_burned_area_full_dataset_2002_2025.csv`

- Covers the period 2002–2025.
- Contains 1,039,680 monthly records.
- Covers 228 countries and 3,610 administrative regions.
- Source: [Global Wildfire Information System (GWIS)](https://gwis.jrc.ec.europa.eu).

---

## Application Versions

The repository contains two user-facing application versions and an optional Java REST API backend.

### 1. Java IDE / Command-Line Version

The original application is written in Java SE and can be executed locally through an IDE such as IntelliJ IDEA, Eclipse, or NetBeans.

**Main workflow:**

1. **Dataset Selection:** Select a target country, such as Tunisia (`TUN`).
2. **Climate Update:** Edit climate metrics for a monitored region (e.g., Jendouba: 42°C, 15% humidity, 9.0 vegetation dryness).
3. **Reforestation:** Convert a monitored region into a `ReforestationZone` and record its tree species and survival data.
4. **Report Generation:** Export a two-page visual PDF report and a CSV summary.

**Main Java components:**

- `Main.java`: Console interface and application workflow.
- `DatasetManager.java`: CSV loading, aggregation, searching, and data management.
- `MonitoredArea.java`: Abstract superclass containing shared area attributes and fire history.
- `ForestZone.java`: Represents active forest zones and climate-related risk.
- `ReforestationZone.java`: Represents post-fire planting and survival tracking.
- `RiskAssessable.java`: Defines the risk assessment interface.
- `InvalidDataException.java`: Handles invalid data and input.
- `PdfReportGenerator.java`: Generates PDF reports and visualizations.

**Object-oriented design:**

- **Abstraction:** `MonitoredArea` provides shared attributes and behavior.
- **Inheritance:** `ForestZone` and `ReforestationZone` extend `MonitoredArea`.
- **Polymorphism:** Both zone types implement their own risk assessment behavior.
- **Encapsulation:** Private fields and validated mutators protect object data.
- **Interfaces:** `RiskAssessable` defines the common risk assessment contract.

The original Java application uses standard Java SE libraries without external dependencies.

### 2. Browser-Based Version (GitHub Pages)

The second version provides a graphical interface accessible through a web browser.

**Live website:**  
https://badis-6.github.io/Wildfire-Risk-and-Reforestation-Tracker/

It is built with HTML, CSS, and JavaScript and runs independently of the Java backend.

**Main files:**

| File | Purpose |
|---|---|
| `index.html` | Web interface structure. |
| `styles.css` | Dashboard styling and responsive layout. |
| `app.js` | Dashboard logic, calculations, rendering, and data management. |
| `data-worker.js` | Background CSV parsing and regional data processing. |
| `data/` | Source dataset and related assets. |

**Execution and deployment:**

- Hosted as a static website through GitHub Pages.
- Runs directly in the browser without Java or Maven.
- Processes the dataset locally using JavaScript and a Web Worker.
- Uses browser `localStorage` to retain user changes locally.

The GitHub Pages version does not require a running Java server. Its browser-side processing is separate from the Spring Boot API.

### 3. Spring Boot REST API (Backend Extension)

The repository also includes a Java backend extension that exposes the original Java functionality through REST endpoints.

It uses Spring Boot and Maven and connects the API to the existing `DatasetManager` and domain classes.

**Backend components** — located in `src/wildfire/api/`:

- `ApiApplication.java`: Spring Boot application entry point.
- `WildfireService.java`: Connects API operations to the Java application logic.
- `WildfireController.java`: Defines the REST endpoints.

**Available API operations include:**

- Dashboard statistics.
- Monitored zones and individual zone details.
- Critical alerts.
- Dataset loading by country.
- Climate updates.
- Reforestation management.
- Zone creation and deletion.
- PDF and CSV report exports.

**Run the backend locally:**

```bash
mvn clean package
mvn spring-boot:run
```

The API is available at:

`http://localhost:8080`

**Important deployment distinction:** GitHub Pages hosts only the static browser application. It does not execute Java or Spring Boot. The REST API must run separately on a Java-compatible server if remote API access is required. The current GitHub Pages version operates independently and does not rely on these API endpoints.

---

## Project File Structure

```text
WildfireTracker/
├── data/
│   └── MCD64A1_burned_area_full_dataset_2002_2025.csv
├── output/
│   ├── Wildfire_Report_<Country>_<Analyst>.pdf
│   └── Wildfire_Summary_<Country>.csv
├── src/
│   └── wildfire/
│       ├── api/
│       │   ├── ApiApplication.java
│       │   ├── WildfireService.java
│       │   └── WildfireController.java
│       ├── RiskAssessable.java
│       ├── InvalidDataException.java
│       ├── MonitoredArea.java
│       ├── ForestZone.java
│       ├── ReforestationZone.java
│       ├── DatasetManager.java
│       ├── PdfReportGenerator.java
│       └── Main.java
├── target/                  # Maven-generated build files
├── index.html               # Browser interface
├── app.js                   # Browser application logic
├── styles.css               # Interface styling
├── data-worker.js           # Background data processing
├── pom.xml                  # Maven configuration
├── setup_wildfire_web.sh    # Backend setup automation
└── README.md
```

### Build and Setup Files

- **`pom.xml`:** Defines the Maven project, Java version, Spring Boot dependencies, and build configuration.
- **`setup_wildfire_web.sh`:** Automates local backend setup. It checks prerequisites, creates a backup, generates the Maven configuration and API classes, and builds the application.
- **`target/`:** Contains compiled classes and packaged Maven build outputs. It is generated automatically during the build.
- **`output/`:** Stores generated PDF and CSV reports.

The setup script prepares the Java backend; it does not deploy the GitHub Pages website.

To run the browser version locally, navigate to the project directory and start a static server:

```bash
python3 -m http.server 8000
```

Then open:

`http://localhost:8000`

---

## Example Output

**Example target country:** USA

The generated PDF report includes:

- Regional wildfire risk cartogram.
- Annual burned-area trend (2002–2025).
- Land-cover breakdown.
- Critical alerts and reforestation summary.

<img width="682" height="967" alt="image" src="https://github.com/user-attachments/assets/4b569070-82a1-4e8e-bb3a-afc980f98cda" />

<img width="682" height="967" alt="image" src="https://github.com/user-attachments/assets/fc0fbb62-69ef-4ef7-ad99-bf848d8eb776" />

---

## Challenges & Limitations

- **Large Dataset:** Processing more than one million records requires efficient filtering and aggregation.
- **Skewed Fire Data:** Approximately 76.99% of records have zero burned area. Severe fire events create a heavily right-skewed distribution, addressed through logarithmic intensity scaling.
- **No Administrative Geometry:** The dataset contains administrative names and codes but no polygon geometries. The PDF therefore uses a risk cartogram rather than a geographically accurate map.
- **Manual Climate Inputs:** Climate indicators are entered manually rather than retrieved from a live meteorological service.
---

## Potential Improvements

- Integrating GeoTools and administrative boundary datasets for geographically accurate mapping.
- Connecting to meteorological APIs such as [Open-Meteo](https://open-meteo.com/) for automated climate inputs.
- Deploying the Spring Boot API on a remote server.
- Adding a shared database and user authentication for persistent, multi-user access.

---

## Authors

- **Badis Zammouri** — `badiszammouri2007@gmail.com`
- **Mohamed Chandoul** — `mohamedchandoul71@gmail.com`
