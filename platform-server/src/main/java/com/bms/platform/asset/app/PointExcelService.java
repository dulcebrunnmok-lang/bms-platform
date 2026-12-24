package com.bms.platform.asset.app;

import com.bms.platform.asset.app.view.PointView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Component;

/**
 * 点位 Excel（.xlsx）模板、导出与解析（T15）。
 *
 * <p>导出与导入共用同一套表头：空数据导出即为导入模板。数值以文本写入，避免 Excel 把 ID 转成科学计数法。
 */
@Component
public class PointExcelService {

    /** 导入/导出列顺序（contracts/openapi/assets.yaml 的 PointUpsert 字段）。 */
    public static final List<String> COLUMNS = List.of(
            "code", "name", "sourceType", "valueType", "fieldDeviceId", "spaceId", "equipId",
            "address", "transform", "unit", "precision", "validMin", "validMax", "acquireMode",
            "pollS", "storeDeadband", "heartbeatS", "writable", "expression", "markers", "tagValues", "enabled");

    /** 模板示例行（导出空数据时也会带上，便于用户按格式填写）。 */
    private static final List<String> EXAMPLE_ROW = List.of(
            "B1-F03-AHU01-SAT", "AHU01 送风温度", "FIELD", "ANALOG", "900001", "10", "6001",
            "{\"objectType\":\"ANALOG_INPUT\",\"objectInstance\":0}", "", "degC", "1", "", "", "POLL",
            "60", "0.1", "900", "false", "", "supply,air,temp,sensor", "", "true");

    /** 原始行：行号用于逐行错误报告。 */
    public record RawRow(int rowNumber, Map<String, String> values) {
    }

    private final ObjectMapper objectMapper;

    public PointExcelService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 空模板（表头 + 示例行）；契约未单列模板接口，空数据导出即同一份模板。 */
    public byte[] template() {
        return write(List.of(), true);
    }

    /** 流式导出（点位较多时避免整份文件驻留内存）；空数据时附带示例行，即导入模板。 */
    public void export(List<PointView> points, OutputStream outputStream) {
        write(points, points.isEmpty(), outputStream);
    }

    public void write(List<PointView> points, boolean includeExample, OutputStream outputStream) {
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(100)) {
            Sheet sheet = workbook.createSheet("points");
            Row header = sheet.createRow(0);
            for (int i = 0; i < COLUMNS.size(); i++) {
                header.createCell(i).setCellValue(COLUMNS.get(i));
            }
            int rowIndex = 1;
            if (includeExample) {
                writeExample(sheet.createRow(rowIndex++));
            }
            for (PointView point : points) {
                writePoint(sheet.createRow(rowIndex++), point);
            }
            workbook.write(outputStream);
            workbook.dispose();
        } catch (IOException ex) {
            throw new IllegalStateException("生成点位 Excel 失败", ex);
        }
    }

    private byte[] write(List<PointView> points, boolean includeExample) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        write(points, includeExample, out);
        return out.toByteArray();
    }

    private static void writeExample(Row row) {
        for (int i = 0; i < EXAMPLE_ROW.size(); i++) {
            row.createCell(i).setCellValue(EXAMPLE_ROW.get(i));
        }
    }

    private void writePoint(Row row, PointView point) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("code", point.code());
        values.put("name", point.name());
        values.put("sourceType", point.sourceType());
        values.put("valueType", point.valueType());
        values.put("fieldDeviceId", id(point.fieldDeviceId()));
        values.put("spaceId", id(point.spaceId()));
        values.put("equipId", id(point.equipId()));
        values.put("address", json(point.address()));
        values.put("transform", json(point.transform()));
        values.put("unit", point.unit());
        values.put("precision", number(point.precision()));
        values.put("validMin", number(point.validMin()));
        values.put("validMax", number(point.validMax()));
        values.put("acquireMode", point.acquireMode());
        values.put("pollS", number(point.pollS()));
        values.put("storeDeadband", number(point.storeDeadband()));
        values.put("heartbeatS", number(point.heartbeatS()));
        values.put("writable", Boolean.toString(point.writable()));
        values.put("expression", point.expression());
        values.put("markers", point.markers() == null ? "" : String.join(",", point.markers()));
        values.put("tagValues", json(point.tagValues()));
        values.put("enabled", Boolean.toString(point.enabled()));
        for (int i = 0; i < COLUMNS.size(); i++) {
            row.createCell(i).setCellValue(values.getOrDefault(COLUMNS.get(i), ""));
        }
    }

    /** 解析上传文件的第一张工作表；行号从 1 开始（与 Excel 界面一致）。 */
    public List<RawRow> parse(InputStream inputStream, String fileName) {
        return PointExcelStreamingReader.read(inputStream, fileName);
    }

    private static String id(Long value) {
        return value == null ? "" : Long.toString(value);
    }

    private static String number(Number value) {
        return value == null ? "" : value.toString();
    }

    private String json(Map<String, Object> value) {
        if (value == null) {
            return "";
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("序列化 JSON 失败", ex);
        }
    }
}
