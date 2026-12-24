package com.bms.platform.realtime.domain;

import com.bms.platform.timeseries.api.Resolution;
import java.time.Duration;

/**
 * 查询精度选择（domain-model.md 10.5 与 api-design.md 3.1）。
 *
 * <p>规则：
 * <ul>
 *   <li>{@code AUTO} 按时间范围选择：≤6 小时原始数据、≤3 天 1 分钟、≤31 天 15 分钟、≤1 年 1 小时、更长 1 天；</li>
 *   <li>开关量与累计量没有 1 分钟、1 天降采样表，自动映射为 15 分钟、1 小时；</li>
 *   <li>估算点数超过 {@code maxPoints} 时逐级升到更粗的精度；</li>
 *   <li>原始数据的行数取决于采样率，无法只按时长估算，返回 0 表示“交给查询时的 LIMIT 判定”。</li>
 * </ul>
 */
public final class ResolutionPlan {

    /** 默认最大返回点数（api-design.md 3.1）。 */
    public static final int DEFAULT_MAX_POINTS = 2000;

    /** 最大返回点数上限（contracts/openapi/realtime.yaml）。 */
    public static final int MAX_MAX_POINTS = 5000;

    private ResolutionPlan() {
    }

    /**
     * 选择实际使用的精度。
     *
     * @param requested   请求的精度；{@code null} 表示 AUTO
     * @param analogOnly  是否全部点位都是模拟量（否则不允许 1 分钟与 1 天）
     * @param rangeMillis 查询时间范围
     * @param maxPoints   单个曲线的最大点数
     */
    public static Resolution choose(Resolution requested, boolean analogOnly, long rangeMillis, int maxPoints) {
        Resolution start = requested == null
                ? normalize(Resolution.forRange(Duration.ofMillis(Math.max(0L, rangeMillis))), analogOnly)
                : normalize(requested, analogOnly);
        return escalateUntilWithin(start, analogOnly, rangeMillis, maxPoints);
    }

    /** 从指定精度开始，逐级升粗直到估算点数不超过 {@code maxPoints}（已是最粗则返回最粗）。 */
    public static Resolution escalateUntilWithin(Resolution start, boolean analogOnly, long rangeMillis, int maxPoints) {
        Resolution resolution = start;
        while (estimatedPoints(resolution, rangeMillis) > maxPoints) {
            Resolution coarser = coarser(resolution, analogOnly);
            if (coarser == resolution) {
                return resolution;
            }
            resolution = coarser;
        }
        return resolution;
    }

    /** 估算某精度下的点数；原始数据无法估算，返回 0。 */
    public static long estimatedPoints(Resolution resolution, long rangeMillis) {
        Duration window = resolution.window();
        if (window == null || window.isZero()) {
            return 0L;
        }
        return rangeMillis / window.toMillis() + 1L;
    }

    /** 把精度映射到有数据的降采样表（开关量/累计量没有 1 分钟与 1 天）。 */
    public static Resolution normalize(Resolution resolution, boolean analogOnly) {
        if (analogOnly) {
            return resolution;
        }
        return switch (resolution) {
            case MINUTE_1 -> Resolution.MINUTE_15;
            case DAY_1 -> Resolution.HOUR_1;
            default -> resolution;
        };
    }

    /** 下一档更粗的精度；已是最粗时返回自身。 */
    public static Resolution coarser(Resolution resolution, boolean analogOnly) {
        if (analogOnly) {
            return switch (resolution) {
                case RAW -> Resolution.MINUTE_1;
                case MINUTE_1 -> Resolution.MINUTE_15;
                case MINUTE_15 -> Resolution.HOUR_1;
                case HOUR_1, DAY_1 -> Resolution.DAY_1;
            };
        }
        return switch (resolution) {
            case RAW -> Resolution.MINUTE_15;
            case MINUTE_1, MINUTE_15 -> Resolution.HOUR_1;
            case HOUR_1, DAY_1 -> Resolution.HOUR_1;
        };
    }
}
