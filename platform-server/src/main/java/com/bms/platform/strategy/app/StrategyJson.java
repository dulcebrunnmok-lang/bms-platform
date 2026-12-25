package com.bms.platform.strategy.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSONB 字段（Object）与强类型列表之间的转换工具。
 */
public final class StrategyJson {

    private StrategyJson() {
    }

    public static List<Map<String, Object>> maps(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                Map<String, Object> row = new LinkedHashMap<>();
                map.forEach((key, value) -> row.put(String.valueOf(key), value));
                result.add(row);
            }
        }
        return result;
    }

    public static <T> List<T> list(Object raw, ObjectMapper mapper, Class<T> type) {
        List<T> result = new ArrayList<>();
        for (Map<String, Object> row : maps(raw)) {
            result.add(mapper.convertValue(row, type));
        }
        return result;
    }

    public static Object json(List<?> rows, ObjectMapper mapper) {
        return mapper.convertValue(rows, Object.class);
    }
}
