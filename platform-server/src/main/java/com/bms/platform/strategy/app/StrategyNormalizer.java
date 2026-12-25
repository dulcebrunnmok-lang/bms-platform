package com.bms.platform.strategy.app;

import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.ErrorCode;
import com.bms.platform.strategy.api.StrategyErrorCode;
import com.bms.platform.strategy.web.dto.StrategyDtos.ActionInput;
import com.bms.platform.strategy.web.dto.StrategyDtos.ExceptionInput;
import com.bms.platform.strategy.web.dto.StrategyDtos.HolidayInput;
import com.bms.platform.strategy.web.dto.StrategyDtos.SlotInput;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 日程/场景配置的归一化与业务校验（contracts/openapi/strategy.yaml）。
 */
public final class StrategyNormalizer {

    private StrategyNormalizer() {
    }

    public static List<Map<String, Object>> holidays(List<HolidayInput> inputs) {
        List<Map<String, Object>> result = new ArrayList<>();
        Set<String> dates = new LinkedHashSet<>();
        for (HolidayInput input : inputs == null ? List.<HolidayInput>of() : inputs) {
            String date = input.date().format(DateTimeFormatter.ISO_LOCAL_DATE);
            if (!dates.add(date)) {
                throw new BizException(StrategyErrorCode.CALENDAR_INVALID, "节假日日期重复：" + date);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", date);
            if (input.name() != null && !input.name().isBlank()) {
                row.put("name", input.name().trim());
            }
            result.add(row);
        }
        return result;
    }

    public static List<Map<String, Object>> slots(List<SlotInput> inputs) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (SlotInput input : inputs == null ? List.<SlotInput>of() : inputs) {
            List<Integer> days = new ArrayList<>(new LinkedHashSet<>(input.daysOfWeek()));
            days.sort(Integer::compareTo);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("daysOfWeek", days);
            row.put("time", input.time());
            row.put("actions", actions(input.actions(), false, StrategyErrorCode.SCHEDULE_INVALID));
            result.add(row);
        }
        return result;
    }

    public static List<Map<String, Object>> exceptions(List<ExceptionInput> inputs) {
        List<Map<String, Object>> result = new ArrayList<>();
        Set<String> dates = new LinkedHashSet<>();
        for (ExceptionInput input : inputs == null ? List.<ExceptionInput>of() : inputs) {
            String date = input.date().format(DateTimeFormatter.ISO_LOCAL_DATE);
            if (!dates.add(date)) {
                throw new BizException(StrategyErrorCode.SCHEDULE_INVALID, "例外日日期重复：" + date);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", date);
            row.put("skip", Boolean.TRUE.equals(input.skip()));
            row.put("actions", actions(input.actions(), false, StrategyErrorCode.SCHEDULE_INVALID));
            result.add(row);
        }
        return result;
    }

    public static List<Map<String, Object>> actions(List<ActionInput> inputs, boolean required,
            ErrorCode errorCode) {
        List<ActionInput> items = inputs == null ? List.of() : inputs;
        if (required && items.isEmpty()) {
            throw new BizException(errorCode, "至少需要一个控制动作");
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (ActionInput input : items) {
            if (input.pointId() == null || input.pointId() <= 0) {
                throw new BizException(errorCode, "动作缺少合法点位");
            }
            Object value = input.value();
            if (value != null && !(value instanceof Number) && !(value instanceof Boolean)
                    && !(value instanceof String)) {
                throw new BizException(errorCode, "动作目标值只支持数值、布尔或字符串");
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("pointId", input.pointId());
            row.put("value", value);
            result.add(row);
        }
        return result;
    }
}
