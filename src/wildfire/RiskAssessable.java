package wildfire;

public interface RiskAssessable {

    double MODERATE_THRESHOLD = 25.0;
    double HIGH_THRESHOLD = 50.0;
    double EXTREME_THRESHOLD = 75.0;

    double calculateRiskScore();

    String getRiskLevel();

    boolean requiresAlert();
}