package com.bms.platform.energy.domain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 虚拟表小时用量计算（energy-calculation.md 第 6 节）。
 *
 * <ul>
 *   <li>按公式引用关系拓扑排序；</li>
 *   <li>任一被引用表在该小时缺失时，虚拟表该小时也缺失；</li>
 *   <li>质量等级取被引用表中最差的一个；结果为负数时保留并给出提示。</li>
 * </ul>
 */
public final class VirtualMeterCalculator {

    /**
     * 虚拟表定义。
     *
     * @param meterId 计量表 ID
     * @param code    计量表编码（公式中引用）
     * @param formula 公式
     */
    public record VirtualMeter(long meterId, String code, String formula) {
    }

    public record Result(Map<Long, List<HourlyUsage>> hoursByMeterId, List<DataAnomaly> anomalies) {
    }

    public static Result calculate(List<VirtualMeter> virtualMeters, Map<String, List<HourlyUsage>> usageByCode) {
        Map<Long, List<HourlyUsage>> results = new LinkedHashMap<>();
        List<DataAnomaly> anomalies = new ArrayList<>();
        Map<String, VirtualMeter> byCode = new HashMap<>();
        virtualMeters.forEach(meter -> byCode.put(meter.code(), meter));
        Set<Long> done = new LinkedHashSet<>();
        for (VirtualMeter meter : virtualMeters) {
            calculateOne(meter, byCode, usageByCode, results, done, anomalies);
        }
        return new Result(results, anomalies);
    }

    private static List<HourlyUsage> calculateOne(VirtualMeter meter, Map<String, VirtualMeter> byCode,
            Map<String, List<HourlyUsage>> usageByCode, Map<Long, List<HourlyUsage>> results,
            Set<Long> done, List<DataAnomaly> anomalies) {
        List<HourlyUsage> cached = results.get(meter.meterId());
        if (cached != null) {
            return cached;
        }
        Map<String, List<HourlyUsage>> referenced = new LinkedHashMap<>();
        for (String code : VirtualMeterFormula.referencedCodes(meter.formula())) {
            List<HourlyUsage> usage = usageByCode.get(code);
            VirtualMeter dependency = byCode.get(code);
            if (usage == null && dependency != null && !done.contains(dependency.meterId())) {
                usage = calculateOne(dependency, byCode, usageByCode, results, done, anomalies);
            }
            referenced.put(code, usage);
        }
        int hourCount = 0;
        for (List<HourlyUsage> usage : referenced.values()) {
            if (usage != null) {
                hourCount = Math.max(hourCount, usage.size());
            }
        }
        List<HourlyUsage> hours = new ArrayList<>(hourCount);
        for (int index = 0; index < hourCount; index++) {
            long hourStart = hourStart(referenced, index);
            Map<String, Double> values = new HashMap<>();
            EnergyQuality quality = EnergyQuality.COMPLETE;
            boolean missing = false;
            for (Map.Entry<String, List<HourlyUsage>> entry : referenced.entrySet()) {
                List<HourlyUsage> usage = entry.getValue();
                if (usage == null || index >= usage.size() || usage.get(index).missing()) {
                    missing = true;
                    break;
                }
                values.put(entry.getKey(), usage.get(index).usage());
                quality = EnergyQuality.worst(quality, usage.get(index).quality());
            }
            if (missing) {
                hours.add(HourlyUsage.missingHour(hourStart));
                continue;
            }
            Double value = VirtualMeterFormula.evaluate(meter.formula(), values);
            if (value == null) {
                hours.add(HourlyUsage.missingHour(hourStart));
                continue;
            }
            if (value < 0) {
                anomalies.add(new DataAnomaly(DataAnomaly.VIRTUAL_NEGATIVE, hourStart, value));
            }
            hours.add(new HourlyUsage(hourStart, value, quality));
        }
        results.put(meter.meterId(), hours);
        done.add(meter.meterId());
        return hours;
    }

    private static long hourStart(Map<String, List<HourlyUsage>> referenced, int index) {
        for (List<HourlyUsage> usage : referenced.values()) {
            if (usage != null && index < usage.size()) {
                return usage.get(index).hourStartMillis();
            }
        }
        return 0L;
    }
}
