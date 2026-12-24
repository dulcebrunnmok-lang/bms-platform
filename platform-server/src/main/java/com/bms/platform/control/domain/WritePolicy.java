package com.bms.platform.control.domain;

import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.CommonErrorCode;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 写点策略（control-safety.md 第 3 节、contracts/schemas/point.write_policy.schema.json）。
 *
 * <p>字段缺失时使用安全默认值：级别默认 L3（最严格），来源默认除 AI 外的全部渠道。
 */
public record WritePolicy(
        ControlLevel level,
        Double min,
        Double max,
        Double step,
        List<Object> allowedValues,
        Integer bacnetPriority,
        int minIntervalS,
        Set<CommandSource> allowedSources,
        List<Interlock> interlocks,
        ReadbackSpec readback) {

    /** 未显式配置 allowedSources 时的渠道：一期 AI 一律不允许直接下发。 */
    private static final Set<CommandSource> DEFAULT_SOURCES =
            EnumSet.of(CommandSource.UI, CommandSource.SCHEDULE, CommandSource.SCENE, CommandSource.RULE,
                    CommandSource.API);

    public WritePolicy {
        allowedValues = allowedValues == null ? null : List.copyOf(allowedValues);
        allowedSources = Set.copyOf(allowedSources);
        interlocks = List.copyOf(interlocks);
    }

    public static WritePolicy parse(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return new WritePolicy(ControlLevel.L3, null, null, null, null, null, 0, DEFAULT_SOURCES, List.of(),
                    ReadbackSpec.DEFAULT);
        }
        return new WritePolicy(
                ControlLevel.parse(raw.get("level")),
                number(raw.get("min")),
                number(raw.get("max")),
                number(raw.get("step")),
                list(raw.get("allowedValues")),
                integer(raw.get("bacnetPriority")),
                integer(raw.get("minIntervalS")) == null ? 0 : Math.max(0, integer(raw.get("minIntervalS"))),
                sources(raw.get("allowedSources")),
                interlocks(raw.get("interlocks")),
                readback(raw.get("readback")));
    }

    public boolean requiresConfirm() {
        return level.requiresConfirm();
    }

    public boolean requiresReason() {
        return level.requiresReason();
    }

    /** 来源是否被允许：同时满足分级渠道限制与 allowedSources。 */
    public boolean allowsSource(CommandSource source) {
        return level.allowsSource(source) && allowedSources.contains(source);
    }

    private static Set<CommandSource> sources(Object raw) {
        List<Object> items = list(raw);
        if (items == null) {
            return DEFAULT_SOURCES;
        }
        Set<CommandSource> result = EnumSet.noneOf(CommandSource.class);
        for (Object item : items) {
            if (item == null) {
                continue;
            }
            try {
                result.add(CommandSource.valueOf(item.toString().trim().toUpperCase(java.util.Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                throw new BizException(CommonErrorCode.VALIDATION_FAILED,
                        "write_policy.allowedSources 含不支持的来源：" + item);
            }
        }
        return result;
    }

    private static List<Interlock> interlocks(Object raw) {
        if (!(raw instanceof List<?> items)) {
            return List.of();
        }
        List<Interlock> result = new ArrayList<>(items.size());
        for (Object item : items) {
            if (item instanceof Map<?, ?> map) {
                Object expression = map.get("expr");
                Object message = map.get("message");
                if (expression != null && message != null) {
                    result.add(new Interlock(expression.toString(), message.toString()));
                }
            }
        }
        return result;
    }

    private static ReadbackSpec readback(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) {
            return ReadbackSpec.DEFAULT;
        }
        return new ReadbackSpec(
                longValue(map.get("delayMs"), ReadbackSpec.DEFAULT.delayMs()),
                doubleValue(map.get("tolerance"), ReadbackSpec.DEFAULT.tolerance()),
                Math.max(1L, longValue(map.get("timeoutMs"), ReadbackSpec.DEFAULT.timeoutMs())));
    }

    private static List<Object> list(Object raw) {
        if (raw instanceof List<?> items) {
            return new ArrayList<>(items);
        }
        return null;
    }

    private static Double number(Object raw) {
        if (raw instanceof Number value) {
            return value.doubleValue();
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return Double.valueOf(text.trim());
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }

    private static Integer integer(Object raw) {
        Double value = number(raw);
        return value == null ? null : value.intValue();
    }

    private static long longValue(Object raw, long fallback) {
        Double value = number(raw);
        return value == null ? fallback : value.longValue();
    }

    private static double doubleValue(Object raw, double fallback) {
        Double value = number(raw);
        return value == null ? fallback : value;
    }

    /** 互锁表达式引用的点位 ID（按出现顺序去重）。 */
    public Set<Long> interlockReferences() {
        Set<Long> references = new LinkedHashSet<>();
        for (Interlock interlock : interlocks) {
            references.addAll(InterlockExpression.references(interlock.expression()));
        }
        return references;
    }
}
