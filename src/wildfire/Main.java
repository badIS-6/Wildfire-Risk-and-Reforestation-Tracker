package wildfire;


import java.io.IOException;
import java.util.List;
import java.util.Scanner;

public class Main {

    private static final String CSV_PATH = "data/MCD64A1_burned_area_full_dataset_2002_2025.csv";
    private static final String OUTPUT_DIR = "output";

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        DatasetManager manager = new DatasetManager();
        PdfReportGenerator pdfGenerator = new PdfReportGenerator();

        System.out.println("WILDFIRE RISK & REFORESTATION TRACKER");

        String analystName = promptNonEmpty(scanner, "Enter analyst full name: ");
        String organization = promptNonEmpty(scanner, "Enter organization/department: ");

        boolean loaded = false;
        while (!loaded) {
            String country = promptNonEmpty(scanner, "Enter country name or ISO3 code (e.g., Tunisia, TUN): ");
            try {
                System.out.println("Loading dataset for " + country + "...");
                manager.loadCountryFromCsv(CSV_PATH, country);
                loaded = true;
                System.out.println("Loaded " + manager.getAreas().size() + " regions for " + manager.getLoadedCountry() + ".");
            } catch (IOException e) {
                System.out.println("File error: " + e.getMessage());
                System.out.println("Verify that " + CSV_PATH + " exists.");
                scanner.close();
                return;
            } catch (InvalidDataException e) {
                System.out.println("Input error: " + e.getMessage());
            }
        }

        boolean running = true;
        while (running) {
            printMenu(manager.getLoadedCountry());
            int choice = promptInt(scanner, "Select an option: ");

            switch (choice) {
                case 1:
                    listAllZones(manager);
                    break;
                case 2:
                    searchZones(scanner, manager);
                    break;
                case 3:
                    updateClimate(scanner, manager);
                    break;
                case 4:
                    logReforestation(scanner, manager);
                    break;
                case 5:
                    addCustomZone(scanner, manager);
                    break;
                case 6:
                    deleteZone(scanner, manager);
                    break;
                case 7:
                    displayAlerts(manager);
                    break;
                case 8:
                    exportReportAndCsv(manager, pdfGenerator, analystName, organization);
                    break;
                case 0:
                    running = false;
                    System.out.println("Exiting Wildfire Risk & Reforestation Tracker.");
                    break;
                default:
                    System.out.println("Invalid option. Please choose between 0 and 8.");
            }
        }

        scanner.close();
    }

    private static void printMenu(String country) {
        System.out.println("\n MENU (" + country + ") ");
        System.out.println("1. List all monitored zones");
        System.out.println("2. Search zones by region name or ID");
        System.out.println("3. Update daily climate metrics (Forest Zone)");
        System.out.println("4. Log reforestation campaign (Convert region)");
        System.out.println("5. Add new custom forest zone");
        System.out.println("6. Delete a monitored zone");
        System.out.println("7. View critical wildfire alerts");
        System.out.println("8. Generate PDF report & save summary CSV");
        System.out.println("0. Exit");
    }

    private static void listAllZones(DatasetManager manager) {
        List<MonitoredArea> areas = manager.getAreas();
        System.out.println("\n MONITORED ZONES (" + areas.size() + ") ");
        for (MonitoredArea area : areas) {
            System.out.println(area.getSummary());
        }
    }

    private static void searchZones(Scanner scanner, DatasetManager manager) {
        String keyword = promptNonEmpty(scanner, "Enter region keyword or ID: ");
        List<MonitoredArea> results = manager.searchByRegion(keyword);
        if (results.isEmpty()) {
            System.out.println("No regions matched: " + keyword);
            return;
        }
        System.out.println("Found " + results.size() + " match(es):");
        for (MonitoredArea area : results) {
            System.out.println(area.getSummary());
        }
    }

    private static void updateClimate(Scanner scanner, DatasetManager manager) {
        String region = promptNonEmpty(scanner, "Enter exact region name or ID: ");
        double temp = promptDouble(scanner, "Enter daily temperature (-50 to 65 C): ");
        double humidity = promptDouble(scanner, "Enter relative humidity (0 to 100 %): ");
        double dryness = promptDouble(scanner, "Enter vegetation dryness index (0 to 10): ");

        try {
            manager.editForestClimate(region, temp, humidity, dryness);
            MonitoredArea updated = manager.findByRegionExact(region);
            System.out.println("Climate updated successfully:");
            System.out.println(updated.getSummary());
        } catch (InvalidDataException e) {
            System.out.println("Validation error: " + e.getMessage());
        }
    }

    private static void logReforestation(Scanner scanner, DatasetManager manager) {
        String region = promptNonEmpty(scanner, "Enter exact region name or ID to reforest: ");
        String species = promptNonEmpty(scanner, "Enter tree species (e.g., Pine): ");
        int planted = promptInt(scanner, "Enter number of trees planted: ");
        int survived = promptInt(scanner, "Enter number of trees survived (0 to " + planted + "): ");
        int year = promptInt(scanner, "Enter planting year: ");

        try {
            ReforestationZone rz = manager.convertToReforestation(region, species, planted, survived, year);
            System.out.println("Reforestation campaign logged:");
            System.out.println(rz.getSummary());
        } catch (InvalidDataException e) {
            System.out.println("Validation error: " + e.getMessage());
        }
    }

    private static void addCustomZone(Scanner scanner, DatasetManager manager) {
        String areaId = promptNonEmpty(scanner, "Enter new zone ID (e.g., CUSTOM.1): ");
        String region = promptNonEmpty(scanner, "Enter region name: ");
        double temp = promptDouble(scanner, "Enter daily temperature (-50 to 65 C): ");
        double humidity = promptDouble(scanner, "Enter relative humidity (0 to 100 %): ");
        double dryness = promptDouble(scanner, "Enter vegetation dryness index (0 to 10): ");

        try {
            ForestZone newZone = new ForestZone(areaId, region, manager.getLoadedCountry(), temp, humidity, dryness);
            manager.addArea(newZone);
            System.out.println("Zone added:");
            System.out.println(newZone.getSummary());
        } catch (InvalidDataException e) {
            System.out.println("Validation error: " + e.getMessage());
        }
    }

    private static void deleteZone(Scanner scanner, DatasetManager manager) {
        String region = promptNonEmpty(scanner, "Enter exact region name or ID to delete: ");
        try {
            if (manager.deleteArea(region)) {
                System.out.println("Zone removed: " + region);
            }
        } catch (InvalidDataException e) {
            System.out.println("Error: " + e.getMessage());
        }
    }

    private static void displayAlerts(DatasetManager manager) {
        List<MonitoredArea> alerts = manager.getCriticalAlerts();
        System.out.println("\n CRITICAL WILDFIRE ALERTS (" + alerts.size() + ") ");
        if (alerts.isEmpty()) {
            System.out.println("No regions currently at HIGH or EXTREME risk.");
            return;
        }
        for (MonitoredArea area : alerts) {
            System.out.println("[ALERT] " + area.getSummary());
        }
    }

    private static void exportReportAndCsv(DatasetManager manager, PdfReportGenerator pdfGenerator,
                                           String analystName, String organization) {
        String safeCountry = manager.getLoadedCountry().replaceAll("[^a-zA-Z0-9_-]", "_");
        String safeAnalyst = analystName.replaceAll("[^a-zA-Z0-9_-]", "_");
        String pdfPath = OUTPUT_DIR + "/Wildfire_Report_" + safeCountry + "_" + safeAnalyst + ".pdf";
        String csvPath = OUTPUT_DIR + "/Wildfire_Summary_" + safeCountry + ".csv";

        try {
            pdfGenerator.generateReport(manager, analystName, organization, pdfPath);
            manager.saveSummaryCsv(csvPath);
            System.out.println("PDF report generated: " + pdfPath);
            System.out.println("Summary CSV saved: " + csvPath);
        } catch (IOException e) {
            System.out.println("Export error: " + e.getMessage());
        }
    }

    private static String promptNonEmpty(Scanner scanner, String message) {
        while (true) {
            System.out.print(message);
            String input = scanner.nextLine().trim();
            if (!input.isEmpty()) {
                return input;
            }
            System.out.println("Input cannot be empty.");
        }
    }

    private static int promptInt(Scanner scanner, String message) {
        while (true) {
            System.out.print(message);
            String input = scanner.nextLine().trim();
            try {
                return Integer.parseInt(input);
            } catch (NumberFormatException e) {
                System.out.println("Invalid integer. Try again.");
            }
        }
    }

    private static double promptDouble(Scanner scanner, String message) {
        while (true) {
            System.out.print(message);
            String input = scanner.nextLine().trim().replace(",", ".");
            try {
                return Double.parseDouble(input);
            } catch (NumberFormatException e) {
                System.out.println("Invalid decimal number. Try again.");
            }
        }
    }
}