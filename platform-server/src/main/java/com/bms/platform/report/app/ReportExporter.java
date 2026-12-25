package com.bms.platform.report.app;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

/** 报表导出：Excel（POI）与 PDF（文字栅格化后嵌入单页 PDF，保证中文可显示）。 */
@Service
public class ReportExporter {

    private static final int PDF_WIDTH = 1240;

    private static final int PDF_HEIGHT = 1754;

    private static final int MAX_ROWS = 40;

    public byte[] excel(Map<String, Object> content) {
        try (Workbook workbook = new XSSFWorkbook();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("报表");
            CellStyle titleStyle = workbook.createCellStyle();
            org.apache.poi.ss.usermodel.Font titleFont = workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            titleStyle.setFont(titleFont);

            int rowIndex = 0;
            Row title = sheet.createRow(rowIndex);
            title.createCell(0).setCellValue(text(content.get("title")));
            title.getCell(0).setCellStyle(titleStyle);
            rowIndex += 1;
            Row period = sheet.createRow(rowIndex);
            period.createCell(0).setCellValue("周期：" + text(content.get("periodStart")) + " ~ "
                    + text(content.get("periodEnd")));
            rowIndex += 2;

            List<String> columns = columns(content);
            Row header = sheet.createRow(rowIndex);
            for (int index = 0; index < columns.size(); index += 1) {
                header.createCell(index).setCellValue(columns.get(index));
            }
            rowIndex += 1;
            for (Map<String, Object> data : rows(content)) {
                Row row = sheet.createRow(rowIndex);
                for (int index = 0; index < columns.size(); index += 1) {
                    Object value = data.get(columns.get(index));
                    if (value instanceof Number number) {
                        row.createCell(index).setCellValue(number.doubleValue());
                    } else {
                        row.createCell(index).setCellValue(value == null ? "" : value.toString());
                    }
                }
                rowIndex += 1;
            }

            Map<String, Object> summary = summary(content);
            if (!summary.isEmpty()) {
                rowIndex += 1;
                Row summaryTitle = sheet.createRow(rowIndex);
                summaryTitle.createCell(0).setCellValue("汇总");
                summaryTitle.getCell(0).setCellStyle(titleStyle);
                rowIndex += 1;
                for (Map.Entry<String, Object> entry : summary.entrySet()) {
                    Row row = sheet.createRow(rowIndex);
                    row.createCell(0).setCellValue(entry.getKey());
                    Object value = entry.getValue();
                    if (value instanceof Number number) {
                        row.createCell(1).setCellValue(number.doubleValue());
                    } else {
                        row.createCell(1).setCellValue(value == null ? "" : value.toString());
                    }
                    rowIndex += 1;
                }
            }
            for (int index = 0; index < columns.size(); index += 1) {
                sheet.autoSizeColumn(index);
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("报表 Excel 生成失败", ex);
        }
    }

    public byte[] pdf(Map<String, Object> content) {
        BufferedImage image = new BufferedImage(PDF_WIDTH, PDF_HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, PDF_WIDTH, PDF_HEIGHT);
            graphics.setColor(new Color(15, 23, 42));
            graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 34));
            graphics.drawString(text(content.get("title")), 70, 100);
            graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 20));
            graphics.setColor(new Color(71, 85, 105));
            graphics.drawString("周期：" + text(content.get("periodStart")) + " ~ "
                    + text(content.get("periodEnd")), 70, 140);

            List<String> columns = columns(content);
            List<Map<String, Object>> rows = rows(content);
            int[] widths = columnWidths(columns.size());
            int y = 200;
            graphics.setColor(new Color(241, 245, 249));
            graphics.fillRect(60, y - 26, PDF_WIDTH - 120, 38);
            graphics.setColor(new Color(15, 23, 42));
            graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
            int x = 70;
            for (int index = 0; index < columns.size(); index += 1) {
                graphics.drawString(trim(columns.get(index), widths[index], graphics), x, y);
                x += widths[index];
            }
            y += 22;
            graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 17));
            graphics.setStroke(new BasicStroke(1f));
            int drawn = 0;
            for (Map<String, Object> data : rows) {
                if (drawn >= MAX_ROWS) {
                    break;
                }
                x = 70;
                for (int index = 0; index < columns.size(); index += 1) {
                    String value = text(data.get(columns.get(index)));
                    graphics.drawString(trim(value, widths[index], graphics), x, y);
                    x += widths[index];
                }
                graphics.setColor(new Color(226, 232, 240));
                graphics.drawLine(60, y + 12, PDF_WIDTH - 60, y + 12);
                graphics.setColor(new Color(15, 23, 42));
                y += 34;
                drawn += 1;
            }
            if (rows.size() > MAX_ROWS) {
                graphics.setColor(new Color(100, 116, 139));
                graphics.drawString("共 " + rows.size() + " 行，PDF 仅展示前 " + MAX_ROWS + " 行，完整数据请导出 Excel。",
                        70, y + 10);
                y += 30;
            }

            Map<String, Object> summary = summary(content);
            if (!summary.isEmpty()) {
                y += 20;
                graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
                graphics.setColor(new Color(15, 23, 42));
                graphics.drawString("汇总", 70, y);
                y += 30;
                graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 18));
                for (Map.Entry<String, Object> entry : summary.entrySet()) {
                    graphics.drawString(entry.getKey() + "：" + text(entry.getValue()), 70, y);
                    y += 28;
                }
            }
        } finally {
            graphics.dispose();
        }
        try (ByteArrayOutputStream jpeg = new ByteArrayOutputStream()) {
            ImageIO.write(image, "jpg", jpeg);
            return wrapPdf(jpeg.toByteArray());
        } catch (IOException ex) {
            throw new IllegalStateException("报表 PDF 生成失败", ex);
        }
    }

    private static byte[] wrapPdf(byte[] jpeg) throws IOException {
        String contentStream = "q 595 0 0 842 0 0 cm /Im0 Do Q\n";
        byte[] contentBytes = contentStream.getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        write(out, "%PDF-1.4\n");
        offsets.add(out.size());
        write(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        offsets.add(out.size());
        write(out, "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");
        offsets.add(out.size());
        write(out, "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] "
                + "/Resources << /XObject << /Im0 4 0 R >> >> /Contents 5 0 R >>\nendobj\n");
        offsets.add(out.size());
        write(out, "4 0 obj\n<< /Type /XObject /Subtype /Image /Width " + PDF_WIDTH + " /Height "
                + PDF_HEIGHT + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length "
                + jpeg.length + " >>\nstream\n");
        out.write(jpeg);
        write(out, "\nendstream\nendobj\n");
        offsets.add(out.size());
        write(out, "5 0 obj\n<< /Length " + contentBytes.length + " >>\nstream\n");
        out.write(contentBytes);
        write(out, "endstream\nendobj\n");
        int xref = out.size();
        write(out, "xref\n0 6\n0000000000 65535 f \n");
        for (int offset : offsets) {
            write(out, String.format("%010d 00000 n \n", offset));
        }
        write(out, "trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
        return out.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.US_ASCII));
    }

    private static int[] columnWidths(int count) {
        if (count <= 0) {
            return new int[0];
        }
        int[] widths = new int[count];
        int base = (PDF_WIDTH - 140) / count;
        for (int index = 0; index < count; index += 1) {
            widths[index] = base;
        }
        return widths;
    }

    private static String trim(String value, int width, Graphics2D graphics) {
        String text = value == null ? "" : value;
        if (graphics.getFontMetrics().stringWidth(text) <= width - 12) {
            return text;
        }
        String suffix = "…";
        int end = text.length();
        while (end > 0 && graphics.getFontMetrics().stringWidth(text.substring(0, end) + suffix) > width - 12) {
            end -= 1;
        }
        return text.substring(0, end) + suffix;
    }

    @SuppressWarnings("unchecked")
    static List<String> columns(Map<String, Object> content) {
        Object value = content.get("columns");
        if (value instanceof List<?> list) {
            return list.stream().map(item -> item == null ? "" : item.toString()).toList();
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> rows(Map<String, Object> content) {
        Object value = content.get("rows");
        if (value instanceof List<?> list) {
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    rows.add((Map<String, Object>) map);
                }
            }
            return rows;
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> summary(Map<String, Object> content) {
        Object value = content.get("summary");
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString();
    }
}
