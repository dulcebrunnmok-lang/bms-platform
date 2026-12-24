package com.bms.platform.asset.app;

import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.shared.error.BizException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.apache.poi.openxml4j.exceptions.OpenXML4JException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.model.SharedStrings;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

/**
 * 流式读取 .xlsx（SAX），避免把整本工作簿加载进内存：5 万行导入时内存占用只与单行有关。
 */
final class PointExcelStreamingReader {

    private PointExcelStreamingReader() {
    }

    static List<PointExcelService.RawRow> read(InputStream inputStream, String fileName) {
        if (fileName == null || !fileName.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw new BizException(AssetErrorCode.IMPORT_FILE_INVALID, "只支持 .xlsx 格式的点位导入文件");
        }
        try (OPCPackage pkg = OPCPackage.open(inputStream)) {
            XSSFReader reader = new XSSFReader(pkg);
            SharedStrings strings = reader.getSharedStringsTable();
            var sheets = reader.getSheetsData();
            if (!sheets.hasNext()) {
                throw new BizException(AssetErrorCode.IMPORT_FILE_INVALID, "导入文件没有工作表");
            }
            SheetHandler handler = new SheetHandler(strings);
            try (InputStream sheet = sheets.next()) {
                SAXParserFactory factory = SAXParserFactory.newInstance();
                factory.setNamespaceAware(true);
                factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                SAXParser parser = factory.newSAXParser();
                XMLReader xmlReader = parser.getXMLReader();
                xmlReader.setContentHandler(handler);
                xmlReader.parse(new InputSource(sheet));
            }
            if (handler.header == null) {
                throw new BizException(AssetErrorCode.IMPORT_FILE_INVALID, "导入文件缺少表头");
            }
            List<String> missing = PointExcelService.COLUMNS.stream()
                    .filter(column -> !handler.header.containsKey(column))
                    .toList();
            if (!missing.isEmpty()) {
                throw new BizException(AssetErrorCode.IMPORT_FILE_INVALID,
                        "导入文件缺少列：" + String.join(",", missing));
            }
            return handler.rows;
        } catch (IOException | OpenXML4JException | SAXException | ParserConfigurationException ex) {
            throw new BizException(AssetErrorCode.IMPORT_FILE_INVALID, "解析 Excel 失败：" + ex.getMessage());
        }
    }

    /** 逐行收集单元格文本；第一行作为表头。 */
    private static final class SheetHandler extends DefaultHandler {

        private final SharedStrings strings;

        private final Map<Integer, String> currentRow = new TreeMap<>();

        private final List<PointExcelService.RawRow> rows = new ArrayList<>();

        private Map<String, Integer> header;

        private int rowNumber;

        private int columnIndex = -1;

        private String cellType;

        private boolean inValue;

        private StringBuilder text;

        private SheetHandler(SharedStrings strings) {
            this.strings = strings;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes) {
            switch (localName) {
                case "row" -> {
                    String r = attributes.getValue("r");
                    rowNumber = r == null ? rowNumber + 1 : Integer.parseInt(r);
                    currentRow.clear();
                }
                case "c" -> {
                    columnIndex = columnIndex(attributes.getValue("r"));
                    cellType = attributes.getValue("t");
                    text = new StringBuilder();
                }
                case "v", "t" -> inValue = true;
                default -> {
                }
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (inValue && text != null) {
                text.append(ch, start, length);
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            switch (localName) {
                case "v", "t" -> inValue = false;
                case "c" -> {
                    if (columnIndex >= 0) {
                        currentRow.put(columnIndex, resolve(cellType, text == null ? "" : text.toString()));
                    }
                    text = null;
                }
                case "row" -> handleRow();
                default -> {
                }
            }
        }

        private void handleRow() {
            if (rowNumber == 1) {
                header = new LinkedHashMap<>();
                currentRow.forEach((index, value) -> {
                    if (!value.isBlank()) {
                        header.put(value.trim(), index);
                    }
                });
                return;
            }
            Map<String, String> values = new LinkedHashMap<>();
            boolean blank = true;
            for (Map.Entry<String, Integer> column : header.entrySet()) {
                String value = currentRow.getOrDefault(column.getValue(), "").trim();
                values.put(column.getKey(), value);
                if (!value.isEmpty()) {
                    blank = false;
                }
            }
            if (!blank) {
                rows.add(new PointExcelService.RawRow(rowNumber, values));
            }
        }

        private String resolve(String type, String raw) {
            if (raw == null || raw.isEmpty()) {
                return "";
            }
            if ("s".equals(type)) {
                try {
                    return strings.getItemAt(Integer.parseInt(raw.trim())).getString();
                } catch (RuntimeException ex) {
                    return raw;
                }
            }
            if ("b".equals(type)) {
                return "1".equals(raw) ? "true" : "false";
            }
            return raw;
        }

        /** 单元格引用（如 AB12）转 0 基列号。 */
        private static int columnIndex(String reference) {
            if (reference == null || reference.isEmpty()) {
                return -1;
            }
            int index = 0;
            for (int i = 0; i < reference.length(); i++) {
                char ch = reference.charAt(i);
                if (Character.isLetter(ch)) {
                    index = index * 26 + (Character.toUpperCase(ch) - 'A' + 1);
                } else {
                    break;
                }
            }
            return index - 1;
        }
    }
}
