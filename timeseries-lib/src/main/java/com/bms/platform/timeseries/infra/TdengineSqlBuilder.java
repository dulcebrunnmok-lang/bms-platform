package com.bms.platform.timeseries.infra;

import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.Resolution;

/**
 * TDengine SQL 生成（domain-model.md 10.2、10.3）。
 *
 * <p>只拼接“表名/列名”这类由代码决定的标识符，所有业务值都通过 JDBC 参数绑定传入。
 * 独立成类便于对 SQL 结构做单元测试（无需数据库）。
 */
public final class TdengineSqlBuilder {

    public static final String RAW_DB = "bms_raw";
    public static final String AGG_DB = "bms_agg";

    /** 原始表列：ts、val、q、rts。 */
    public static final int RAW_VALUE_COLUMNS = 4;

    /** 降采样表列：ts + 6 个统计列。 */
    public static final int ANALOG_BUCKET_COLUMNS = 7;

    /** 开关量降采样表列：ts + 2 列。 */
    public static final int DIGITAL_BUCKET_COLUMNS = 3;

    private TdengineSqlBuilder() {
    }

    /** 原始超级表名。 */
    public static String rawStable(PointValueType.Family family) {
        return switch (family) {
            case ANALOG -> "st_analog";
            case DIGITAL -> "st_digital";
            case ACCUM -> "st_accum";
        };
    }

    /**
     * 降采样超级表名。开关量与累计量一期的窗口是 15 分钟和 1 小时；
     * 模拟量另有 1 分钟与 1 天。
     */
    public static String aggregateStable(PointValueType.Family family, Resolution resolution) {
        String suffix = switch (resolution) {
            case MINUTE_1 -> "1m";
            case MINUTE_15 -> "15m";
            case HOUR_1 -> "1h";
            case DAY_1 -> "1d";
            case RAW -> throw new IllegalArgumentException("RAW 没有降采样表");
        };
        if (family == PointValueType.Family.DIGITAL && (resolution == Resolution.MINUTE_1
                || resolution == Resolution.DAY_1)) {
            throw new IllegalArgumentException("开关量只有 15 分钟与 1 小时降采样");
        }
        if (family == PointValueType.Family.ACCUM && (resolution == Resolution.MINUTE_1
                || resolution == Resolution.DAY_1)) {
            throw new IllegalArgumentException("累计量只有 15 分钟与 1 小时降采样");
        }
        String prefix = switch (family) {
            case ANALOG -> "st_analog_";
            case DIGITAL -> "st_digital_";
            case ACCUM -> "st_accum_";
        };
        return prefix + suffix;
    }

    /** 原始数据子表名：t_{pointId}（domain-model.md 10.2）。 */
    public static String childTable(long pointId) {
        return "t_" + pointId;
    }

    /** 日聚合子表名：d_{pointId}（与流计算生成的子表区分开）。 */
    public static String dailyChildTable(long pointId) {
        return "d_" + pointId;
    }

    /** 自动建表写入：INSERT INTO ... USING ... TAGS(?,?,?) VALUES (...)。 */
    public static String insertRaw(PointValueType.Family family, long pointId, int rows) {
        StringBuilder sql = new StringBuilder(64 + rows * 16)
                .append("INSERT INTO ").append(RAW_DB).append('.').append(childTable(pointId))
                .append(" USING ").append(RAW_DB).append('.').append(rawStable(family))
                .append(" TAGS (?, ?, ?) VALUES ");
        for (int i = 0; i < rows; i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append("(?, ?, ?, ?)");
        }
        return sql.toString();
    }

    /*
     * 时间列统一 CAST 成 BIGINT（epoch 毫秒）：TDengine JDBC 驱动会按 JVM 默认时区
     * 转换 TIMESTAMP，直接读 getTimestamp 在非 UTC 环境会整体偏移；读写都用整数可彻底规避。
     */
    public static String selectRaw(PointValueType.Family family) {
        return "SELECT CAST(ts AS BIGINT), val, q, CAST(rts AS BIGINT) FROM " + RAW_DB + '.'
                + rawStable(family)
                + " WHERE tbname = ? AND ts >= ? AND ts <= ? ORDER BY ts";
    }

    /** 带 LIMIT 的原始数据查询（M05 的 maxPoints 判定）。 */
    public static String selectRawWithLimit(PointValueType.Family family) {
        return selectRaw(family) + " LIMIT ?";
    }

    public static String selectAnalog(Resolution resolution) {
        return "SELECT CAST(ts AS BIGINT), avg_val, min_val, max_val, first_val, last_val, cnt FROM "
                + AGG_DB + '.' + aggregateStable(PointValueType.Family.ANALOG, resolution)
                + " WHERE tbname = ? AND ts >= ? AND ts <= ? ORDER BY ts";
    }

    public static String selectDigital(Resolution resolution) {
        return "SELECT CAST(ts AS BIGINT), last_val, changes FROM "
                + AGG_DB + '.' + aggregateStable(PointValueType.Family.DIGITAL, resolution)
                + " WHERE tbname = ? AND ts >= ? AND ts <= ? ORDER BY ts";
    }

    public static String selectAccum(Resolution resolution) {
        return "SELECT CAST(ts AS BIGINT), first_val, last_val, min_val, max_val, cnt FROM "
                + AGG_DB + '.' + aggregateStable(PointValueType.Family.ACCUM, resolution)
                + " WHERE tbname = ? AND ts >= ? AND ts <= ? ORDER BY ts";
    }

    public static String selectLatest(PointValueType.Family family) {
        return "SELECT CAST(ts AS BIGINT), val, q, CAST(rts AS BIGINT) FROM "
                + RAW_DB + '.' + rawStable(family) + " WHERE tbname = ? ORDER BY ts DESC LIMIT 1";
    }

    /** 单表小时用量子表名：e_{meterId}（domain-model.md 10.3）。 */
    public static String energyChildTable(long meterId) {
        return "e_" + meterId;
    }

    /** 小时用量写入：标签为 project_id、meter_id。 */
    public static String insertEnergyHourly(long meterId, int rows) {
        StringBuilder sql = new StringBuilder(64 + rows * 16)
                .append("INSERT INTO ").append(AGG_DB).append('.').append(energyChildTable(meterId))
                .append(" USING ").append(AGG_DB).append(".st_energy_1h TAGS (?, ?) VALUES ");
        for (int i = 0; i < rows; i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append("(?, ?, ?)");
        }
        return sql.toString();
    }

    /** 小时用量查询：用 tbname 过滤，避免访问不存在的子表报错。 */
    public static String selectEnergyHourly() {
        return "SELECT CAST(ts AS BIGINT), usage, q FROM " + AGG_DB + ".st_energy_1h"
                + " WHERE tbname = ? AND ts >= ? AND ts < ? ORDER BY ts";
    }

    /** 日聚合写入（应用按时区计算，修订 A2）。 */
    public static String insertAnalogDaily(long pointId, int rows) {
        StringBuilder sql = new StringBuilder(64 + rows * 20)
                .append("INSERT INTO ").append(AGG_DB).append('.').append(dailyChildTable(pointId))
                .append(" USING ").append(AGG_DB).append(".st_analog_1d TAGS (?, ?) VALUES ");
        for (int i = 0; i < rows; i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append("(?, ?, ?, ?, ?, ?, ?)");
        }
        return sql.toString();
    }
}
