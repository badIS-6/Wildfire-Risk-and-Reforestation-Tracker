package wildfire;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

public class PdfReportGenerator {

    private static final int PAGE_WIDTH_PX = 1240;
    private static final int PAGE_HEIGHT_PX = 1754;
    private static final int MARGIN = 60;
    private static final String HEADER_IMAGE_PATH = "data/Wildfire.jpg";
    private static final String LOGO_IMAGE_PATH = "data/MSE_logo.jpg";

    public void generateReport(DatasetManager manager, String analystName,
                               String organization, String outputPdfPath) throws IOException {
        BufferedImage page1 = renderPage1(manager, analystName, organization);
        BufferedImage page2 = renderPage2(manager);

        byte[] jpeg1 = toJpegBytes(page1);
        byte[] jpeg2 = toJpegBytes(page2);

        File outFile = new File(outputPdfPath);
        File parent = outFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        writeTwoPagePdf(outFile, jpeg1, jpeg2);
    }

    private BufferedImage renderPage1(DatasetManager manager, String analystName, String organization) {
        BufferedImage img = new BufferedImage(PAGE_WIDTH_PX, PAGE_HEIGHT_PX, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = createGraphics(img);

        g.setColor(Color.WHITE);
        g.fillRect(0, 0, PAGE_WIDTH_PX, PAGE_HEIGHT_PX);

        int contentW = PAGE_WIDTH_PX - 2 * MARGIN;
        int currentY = 45;

        BufferedImage headerPhoto = loadImageSafely(HEADER_IMAGE_PATH);
        if (headerPhoto != null) {
            int maxPhotoH = 180;
            double scale = Math.min((double) contentW / headerPhoto.getWidth(), (double) maxPhotoH / headerPhoto.getHeight());
            int drawW = (int) (headerPhoto.getWidth() * scale);
            int drawH = (int) (headerPhoto.getHeight() * scale);
            int drawX = MARGIN + (contentW - drawW) / 2;
            g.drawImage(headerPhoto, drawX, currentY, drawW, drawH, null);
            currentY += drawH + 28;
        } else {
            currentY += 10;
        }

        g.setColor(Color.DARK_GRAY);
        g.setFont(new Font("SansSerif", Font.PLAIN, 18));
        g.drawString(LocalDate.now().toString(), MARGIN, currentY);
        currentY += 46;

        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 38));
        String title = "Wildfire Risk and Reforestation in " + manager.getLoadedCountry();
        g.drawString(truncate(g.getFontMetrics(), title, contentW), MARGIN, currentY);
        currentY += 34;

        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        g.drawString(analystName + "  |  " + organization, MARGIN, currentY);
        currentY += 20;

        g.setColor(Color.BLACK);
        g.setStroke(new BasicStroke(1.5f));
        g.drawLine(MARGIN, currentY, PAGE_WIDTH_PX - MARGIN, currentY);
        currentY += 26;

        List<MonitoredArea> areas = manager.getAreas();
        List<MonitoredArea> alerts = manager.getCriticalAlerts();
        double totalBurned = 0.0;
        for (MonitoredArea a : areas) {
            totalBurned += a.getTotalBurnedArea();
        }

        int cardW = (contentW - 60) / 4;
        int cardH = 100;
        drawKpiCard(g, MARGIN, currentY, cardW, cardH, "Monitored Regions", String.valueOf(areas.size()));
        drawKpiCard(g, MARGIN + (cardW + 20), currentY, cardW, cardH, "Critical Alerts", String.valueOf(alerts.size()));
        drawKpiCard(g, MARGIN + 2 * (cardW + 20), currentY, cardW, cardH, "Total Burned (ha)", String.format("%,.0f", totalBurned));
        String survText = manager.getReforestationCount() > 0
                ? String.format("%.1f%% (%d)", manager.getAverageSurvivalRate(), manager.getReforestationCount())
                : "None";
        drawKpiCard(g, MARGIN + 3 * (cardW + 20), currentY, cardW, cardH, "Avg Tree Survival", survText);

        currentY += cardH + 45;

        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 24));
        g.drawString("Regional Wildfire Risk Heat-Map (Spatial Cartogram)", MARGIN, currentY);
        currentY += 20;

        int legendH = 85;
        int mapH = PAGE_HEIGHT_PX - currentY - legendH - 45;
        drawRiskHeatMap(g, areas, MARGIN, currentY, contentW, mapH);

        drawLegend(g, MARGIN, currentY + mapH + 22);

        g.dispose();
        return img;
    }

    private BufferedImage renderPage2(DatasetManager manager) {
        BufferedImage img = new BufferedImage(PAGE_WIDTH_PX, PAGE_HEIGHT_PX, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = createGraphics(img);

        g.setColor(Color.WHITE);
        g.fillRect(0, 0, PAGE_WIDTH_PX, PAGE_HEIGHT_PX);

        int contentW = PAGE_WIDTH_PX - 2 * MARGIN;

        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        g.drawString("Historical Analytics & Action Summary - " + manager.getLoadedCountry(), MARGIN, 80);
        g.setStroke(new BasicStroke(1.5f));
        g.drawLine(MARGIN, 98, PAGE_WIDTH_PX - MARGIN, 98);

        g.setFont(new Font("SansSerif", Font.BOLD, 22));
        g.drawString("1. Annual Burned Area Trend (2002-2025)", MARGIN, 140);
        drawYearlyBarChart(g, manager.getYearlyTotals(), MARGIN, 158, contentW, 330);

        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 22));
        g.drawString("2. Cumulative Burned Area by Land-Cover Type", MARGIN, 535);
        drawLandCoverChart(g, manager.getLandCoverTotals(), MARGIN, 553, contentW, 265);

        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 22));
        g.drawString("3. Critical Alerts & Reforestation Campaigns", MARGIN, 865);
        drawSummaryTable(g, manager, MARGIN, 885, contentW, 565);

        drawAboutSection(g, MARGIN, 1485, contentW, 215);

        g.dispose();
        return img;
    }

    private void drawKpiCard(Graphics2D g, int x, int y, int w, int h, String label, String value) {
        g.setColor(Color.WHITE);
        g.fillRect(x, y, w, h);
        g.setColor(Color.BLACK);
        g.setStroke(new BasicStroke(1.2f));
        g.drawRect(x, y, w, h);

        g.setColor(Color.DARK_GRAY);
        g.setFont(new Font("SansSerif", Font.PLAIN, 16));
        g.drawString(label, x + 16, y + 32);

        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 28));
        g.drawString(value, x + 16, y + 76);
    }

    private void drawRiskHeatMap(Graphics2D g, List<MonitoredArea> areas, int x, int y, int w, int h) {
        g.setColor(Color.WHITE);
        g.fillRect(x, y, w, h);
        g.setColor(new Color(180, 180, 180));
        g.setStroke(new BasicStroke(1f));
        g.drawRect(x, y, w, h);

        if (areas.isEmpty()) {
            return;
        }

        int count = areas.size();
        int cols = (int) Math.ceil(Math.sqrt(count * ((double) w / h)));
        cols = Math.max(1, Math.min(cols, 8));
        int rows = (int) Math.ceil((double) count / cols);

        int gap = 8;
        int tileW = (w - gap * (cols + 1)) / cols;
        int tileH = Math.min(130, (h - gap * (rows + 1)) / rows);
        tileH = Math.max(38, tileH);

        int maxDisplay = Math.min(count, cols * ((h - gap) / (tileH + gap)));

        for (int i = 0; i < maxDisplay; i++) {
            MonitoredArea area = areas.get(i);
            int r = i / cols;
            int c = i % cols;
            int tx = x + gap + c * (tileW + gap);
            int ty = y + gap + r * (tileH + gap);

            Color fill = getRiskColor(area.getRiskLevel());
            g.setColor(fill);
            g.fillRoundRect(tx, ty, tileW, tileH, 8, 8);
            g.setColor(fill.darker());
            g.drawRoundRect(tx, ty, tileW, tileH, 8, 8);

            g.setColor(area.getRiskLevel().equals("MODERATE") ? Color.BLACK : Color.WHITE);
            int fontSize = tileH > 65 ? 16 : 12;
            g.setFont(new Font("SansSerif", Font.BOLD, fontSize));
            String tag = (area instanceof ReforestationZone) ? "[R] " : "[F] ";
            String name = truncate(g.getFontMetrics(), tag + area.getRegionName(), tileW - 14);
            g.drawString(name, tx + 8, ty + (tileH > 65 ? 28 : 18));

            g.setFont(new Font("SansSerif", Font.PLAIN, fontSize - 2));
            String scoreLine = String.format("Risk: %.1f (%s)", area.calculateRiskScore(), area.getRiskLevel());
            g.drawString(truncate(g.getFontMetrics(), scoreLine, tileW - 14), tx + 8, ty + (tileH > 65 ? 54 : 33));

            if (tileH > 85) {
                String burnedLine = String.format("Burned: %,.0f ha", area.getTotalBurnedArea());
                g.drawString(truncate(g.getFontMetrics(), burnedLine, tileW - 14), tx + 8, ty + 78);
            }
        }
    }

    private void drawLegend(Graphics2D g, int x, int y) {
        String[] labels = {"LOW (0-24)", "MODERATE (25-49)", "HIGH (50-74) [ALERT]", "EXTREME (75-100) [ALERT]"};
        String[] levels = {"LOW", "MODERATE", "HIGH", "EXTREME"};
        int cx = x;
        g.setFont(new Font("SansSerif", Font.BOLD, 16));
        for (int i = 0; i < labels.length; i++) {
            g.setColor(getRiskColor(levels[i]));
            g.fillRoundRect(cx, y, 22, 22, 5, 5);
            g.setColor(Color.BLACK);
            g.drawString(labels[i], cx + 30, y + 17);
            cx += 265;
        }
        g.setFont(new Font("SansSerif", Font.PLAIN, 15));
        g.drawString("[F] = Forest Zone     [R] = Reforestation Zone", x, y + 48);
    }

    private void drawYearlyBarChart(Graphics2D g, Map<Integer, Double> yearlyTotals, int x, int y, int w, int h) {
        g.setColor(Color.WHITE);
        g.fillRect(x, y, w, h);
        g.setColor(new Color(180, 180, 180));
        g.setStroke(new BasicStroke(1f));
        g.drawRect(x, y, w, h);

        if (yearlyTotals.isEmpty()) {
            return;
        }

        double maxVal = 1.0;
        for (double v : yearlyTotals.values()) {
            if (v > maxVal) {
                maxVal = v;
            }
        }

        int padLeft = 95;
        int padBottom = 50;
        int padTop = 25;
        int padRight = 25;
        int plotW = w - padLeft - padRight;
        int plotH = h - padTop - padBottom;

        g.setColor(Color.BLACK);
        g.setStroke(new BasicStroke(1.5f));
        g.drawLine(x + padLeft, y + padTop, x + padLeft, y + padTop + plotH);
        g.drawLine(x + padLeft, y + padTop + plotH, x + padLeft + plotW, y + padTop + plotH);

        g.setFont(new Font("SansSerif", Font.PLAIN, 13));
        for (int i = 0; i <= 4; i++) {
            int gy = y + padTop + plotH - (int) (plotH * (i / 4.0));
            g.setColor(new Color(225, 225, 225));
            g.drawLine(x + padLeft + 1, gy, x + padLeft + plotW, gy);
            g.setColor(Color.BLACK);
            String label = String.format("%,.0f", maxVal * (i / 4.0));
            g.drawString(label, x + 10, gy + 5);
        }

        List<Integer> years = new ArrayList<>(yearlyTotals.keySet());
        int n = years.size();
        int barSlot = plotW / Math.max(1, n);
        int barW = Math.max(8, barSlot - 8);

        for (int i = 0; i < n; i++) {
            int year = years.get(i);
            double val = yearlyTotals.get(year);
            int barH = (int) ((val / maxVal) * plotH);
            int bx = x + padLeft + i * barSlot + (barSlot - barW) / 2;
            int by = y + padTop + plotH - barH;

            g.setColor(new Color(232, 93, 4));
            g.fillRect(bx, by, barW, barH);

            if (i % 2 == 0 || n <= 12) {
                g.setColor(Color.BLACK);
                g.drawString(String.valueOf(year), bx - 4, y + padTop + plotH + 22);
            }
        }
    }

    private void drawLandCoverChart(Graphics2D g, Map<String, Double> landCover, int x, int y, int w, int h) {
        g.setColor(Color.WHITE);
        g.fillRect(x, y, w, h);
        g.setColor(new Color(180, 180, 180));
        g.setStroke(new BasicStroke(1f));
        g.drawRect(x, y, w, h);

        double maxVal = 1.0;
        for (double v : landCover.values()) {
            if (v > maxVal) {
                maxVal = v;
            }
        }

        Color[] palette = {
            new Color(45, 106, 79),
            new Color(217, 119, 6),
            new Color(234, 88, 12),
            new Color(37, 99, 235),
            new Color(107, 114, 128)
        };

        int rowH = (h - 30) / Math.max(1, landCover.size());
        int labelW = 160;
        int maxBarW = w - labelW - 180;
        int idx = 0;

        for (Map.Entry<String, Double> entry : landCover.entrySet()) {
            int ry = y + 18 + idx * rowH;
            int barW = (int) ((entry.getValue() / maxVal) * maxBarW);

            g.setColor(Color.BLACK);
            g.setFont(new Font("SansSerif", Font.BOLD, 16));
            g.drawString(entry.getKey(), x + 20, ry + 24);

            g.setColor(palette[idx % palette.length]);
            g.fillRoundRect(x + labelW, ry + 5, Math.max(4, barW), 26, 5, 5);

            g.setColor(Color.BLACK);
            g.setFont(new Font("SansSerif", Font.PLAIN, 15));
            g.drawString(String.format("%,.1f ha", entry.getValue()), x + labelW + Math.max(4, barW) + 12, ry + 24);
            idx++;
        }
    }

    private void drawSummaryTable(Graphics2D g, DatasetManager manager, int x, int y, int w, int h) {
        g.setColor(Color.WHITE);
        g.fillRect(x, y, w, h);
        g.setColor(Color.BLACK);
        g.setStroke(new BasicStroke(1.2f));
        g.drawRect(x, y, w, h);

        int headerH = 38;
        g.setFont(new Font("SansSerif", Font.BOLD, 16));
        g.drawString("Region", x + 15, y + 25);
        g.drawString("Type", x + 270, y + 25);
        g.drawString("Risk Score", x + 470, y + 25);
        g.drawString("Status / Details", x + 620, y + 25);
        g.drawLine(x, y + headerH, x + w, y + headerH);

        List<MonitoredArea> rows = new ArrayList<>();
        for (MonitoredArea a : manager.getAreas()) {
            if (a.requiresAlert() || a instanceof ReforestationZone) {
                rows.add(a);
            }
        }
        if (rows.isEmpty()) {
            for (int i = 0; i < Math.min(12, manager.getAreas().size()); i++) {
                rows.add(manager.getAreas().get(i));
            }
        }

        int rowH = 40;
        int maxRows = Math.min(rows.size(), (h - headerH) / rowH);
        g.setFont(new Font("SansSerif", Font.PLAIN, 15));
        g.setStroke(new BasicStroke(0.8f));

        for (int i = 0; i < maxRows; i++) {
            MonitoredArea a = rows.get(i);
            int ry = y + headerH + i * rowH;

            g.setColor(Color.BLACK);
            g.drawString(truncate(g.getFontMetrics(), a.getRegionName(), 240), x + 15, ry + 26);
            g.drawString(a.getZoneType(), x + 270, ry + 26);
            g.drawString(String.format("%.1f (%s)", a.calculateRiskScore(), a.getRiskLevel()), x + 470, ry + 26);

            String detail;
            if (a instanceof ReforestationZone) {
                ReforestationZone rz = (ReforestationZone) a;
                detail = String.format("%s | Survival: %.1f%% (%d/%d)",
                        rz.getTreeSpecies(), rz.calculateSurvivalRate(), rz.getTreesSurvived(), rz.getTreesPlanted());
            } else {
                ForestZone fz = (ForestZone) a;
                detail = String.format("T=%.1fC, H=%.0f%%, Dry=%.1f | %s",
                        fz.getTemperatureC(), fz.getHumidityPct(), fz.getVegetationDryness(),
                        fz.requiresAlert() ? "ALERT" : "Normal");
            }
            g.drawString(truncate(g.getFontMetrics(), detail, w - 635), x + 620, ry + 26);

            if (i < maxRows - 1) {
                g.setColor(new Color(200, 200, 200));
                g.drawLine(x, ry + rowH, x + w, ry + rowH);
            }
        }
    }

    private void drawAboutSection(Graphics2D g, int x, int y, int w, int h) {
        g.setColor(Color.WHITE);
        g.fillRect(x, y, w, h);
        g.setColor(Color.BLACK);
        g.setStroke(new BasicStroke(1.2f));
        g.drawRect(x, y, w, h);

        int textX = x + 20;
        int ty = y + 32;

        g.setFont(new Font("SansSerif", Font.BOLD, 18));
        g.drawString("Data Source & Software Information", textX, ty);
        ty += 28;

        g.setFont(new Font("SansSerif", Font.PLAIN, 15));
        g.drawString("⏺ Wildfire data Source: MCD64A1 Burned Area Full Dataset (2002-2025)", textX, ty);
        ty += 26;

        g.drawString("⏺ Engineered by: Badis Zammouri & Mohamed Chandoul (Manouba School of Engineering)", textX, ty);
        ty += 26;

        g.drawString("⏺ Emails: badiszammouri2007@gmail.com  |  mohamedchandoul71@gmail.com", textX, ty);
        ty += 26;

        g.drawString("⏺ Project Repository: https://github.com/badIS-6/Wildfire-Risk-and-Reforestation-Tracker", textX, ty);

        BufferedImage logo = loadImageSafely(LOGO_IMAGE_PATH);
        if (logo != null) {
            int maxLogoW = 170;
            int maxLogoH = 120;
            double scale = Math.min((double) maxLogoW / logo.getWidth(), (double) maxLogoH / logo.getHeight());
            int drawW = (int) (logo.getWidth() * scale);
            int drawH = (int) (logo.getHeight() * scale);
            int drawX = x + w - drawW - 22;
            int drawY = y + (h - drawH) / 2;
            g.drawImage(logo, drawX, drawY, drawW, drawH, null);
        }
    }

    private BufferedImage loadImageSafely(String path) {
        try {
            File file = new File(path);
            if (file.exists() && file.isFile()) {
                return ImageIO.read(file);
            }
        } catch (IOException e) {
            return null;
        }
        return null;
    }

    private Color getRiskColor(String riskLevel) {
        switch (riskLevel) {
            case "EXTREME":
                return new Color(185, 28, 28);
            case "HIGH":
                return new Color(234, 88, 12);
            case "MODERATE":
                return new Color(250, 204, 21);
            default:
                return new Color(45, 106, 79);
        }
    }

    private Graphics2D createGraphics(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return g;
    }

    private String truncate(FontMetrics fm, String text, int maxWidth) {
        if (fm.stringWidth(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int len = text.length();
        while (len > 0 && fm.stringWidth(text.substring(0, len) + ellipsis) > maxWidth) {
            len--;
        }
        return text.substring(0, len) + ellipsis;
    }

    private byte[] toJpegBytes(BufferedImage img) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", baos);
        return baos.toByteArray();
    }

    private void writeTwoPagePdf(File outFile, byte[] jpeg1, byte[] jpeg2) throws IOException {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        int[] offsets = new int[9];

        writeAscii(pdf, "%PDF-1.4\n");

        offsets[1] = pdf.size();
        writeAscii(pdf, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

        offsets[2] = pdf.size();
        writeAscii(pdf, "2 0 obj\n<< /Type /Pages /Kids [3 0 R 6 0 R] /Count 2 >>\nendobj\n");

        offsets[3] = pdf.size();
        writeAscii(pdf, "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /XObject << /Im1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n");

        offsets[4] = pdf.size();
        writeAscii(pdf, "4 0 obj\n<< /Type /XObject /Subtype /Image /Width " + PAGE_WIDTH_PX + " /Height " + PAGE_HEIGHT_PX
                + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length " + jpeg1.length + " >>\nstream\n");
        pdf.write(jpeg1);
        writeAscii(pdf, "\nendstream\nendobj\n");

        byte[] content1 = "q 595 0 0 842 0 0 cm /Im1 Do Q\n".getBytes(StandardCharsets.US_ASCII);
        offsets[5] = pdf.size();
        writeAscii(pdf, "5 0 obj\n<< /Length " + content1.length + " >>\nstream\n");
        pdf.write(content1);
        writeAscii(pdf, "endstream\nendobj\n");

        offsets[6] = pdf.size();
        writeAscii(pdf, "6 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /XObject << /Im2 7 0 R >> >> /Contents 8 0 R >>\nendobj\n");

        offsets[7] = pdf.size();
        writeAscii(pdf, "7 0 obj\n<< /Type /XObject /Subtype /Image /Width " + PAGE_WIDTH_PX + " /Height " + PAGE_HEIGHT_PX
                + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length " + jpeg2.length + " >>\nstream\n");
        pdf.write(jpeg2);
        writeAscii(pdf, "\nendstream\nendobj\n");

        byte[] content2 = "q 595 0 0 842 0 0 cm /Im2 Do Q\n".getBytes(StandardCharsets.US_ASCII);
        offsets[8] = pdf.size();
        writeAscii(pdf, "8 0 obj\n<< /Length " + content2.length + " >>\nstream\n");
        pdf.write(content2);
        writeAscii(pdf, "endstream\nendobj\n");

        int xrefOffset = pdf.size();
        writeAscii(pdf, "xref\n0 9\n");
        writeAscii(pdf, "0000000000 65535 f \n");
        for (int i = 1; i <= 8; i++) {
            writeAscii(pdf, String.format("%010d 00000 n \n", offsets[i]));
        }
        writeAscii(pdf, "trailer\n<< /Size 9 /Root 1 0 R >>\nstartxref\n" + xrefOffset + "\n%%EOF\n");

        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            pdf.writeTo(fos);
        }
    }

    private void writeAscii(ByteArrayOutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.US_ASCII));
    }
}