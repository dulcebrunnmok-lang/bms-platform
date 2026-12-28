package com.bms.platform.timeseries.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.platform.timeseries.api.PointValueType;
import com.bms.platform.timeseries.api.Resolution;
import org.junit.jupiter.api.Test;

class TdengineSqlBuilderTest {

    @Test
    void insertRaw_shouldUseAutoCreateSyntaxAndBoundParameters() {
        String sql = TdengineSqlBuilder.insertRaw(PointValueType.Family.ANALOG, 10001L, 3);

        assertThat(sql).isEqualTo("INSERT INTO bms_raw.t_10001 USING bms_raw.st_analog "
                + "TAGS (?, ?, ?) VALUES (?, ?, ?, ?), (?, ?, ?, ?), (?, ?, ?, ?)");
    }

    @Test
    void insertRaw_whenDigital_shouldUseDigitalStable() {
        String sql = TdengineSqlBuilder.insertRaw(PointValueType.Family.DIGITAL, 7L, 1);

        assertThat(sql).contains("USING bms_raw.st_digital").contains("bms_raw.t_7");
    }

    @Test
    void selectRaw_shouldFilterByTbnameAndTimeRange() {
        String sql = TdengineSqlBuilder.selectRaw(PointValueType.Family.ACCUM);

        assertThat(sql).isEqualTo("SELECT CAST(ts AS BIGINT), val, q, CAST(rts AS BIGINT) "
                + "FROM bms_raw.st_accum WHERE tbname = ? AND ts >= ? AND ts <= ? ORDER BY ts");
    }

    @Test
    void selectAnalog_shouldTargetResolutionTable() {
        assertThat(TdengineSqlBuilder.selectAnalog(Resolution.MINUTE_15))
                .contains("FROM bms_agg.st_analog_15m")
                .contains("avg_val, min_val, max_val, first_val, last_val, cnt");
        assertThat(TdengineSqlBuilder.selectAnalog(Resolution.DAY_1)).contains("bms_agg.st_analog_1d");
    }

    @Test
    void selectDigital_shouldRejectUnsupportedResolution() {
        assertThatThrownBy(() -> TdengineSqlBuilder.selectDigital(Resolution.MINUTE_1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TdengineSqlBuilder.selectDigital(Resolution.RAW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void selectAccum_shouldReturnFirstLastMinMaxCount() {
        assertThat(TdengineSqlBuilder.selectAccum(Resolution.HOUR_1))
                .contains("FROM bms_agg.st_accum_1h")
                .contains("first_val, last_val, min_val, max_val, cnt");
    }

    @Test
    void selectLatest_shouldOrderByTsDesc() {
        assertThat(TdengineSqlBuilder.selectLatest(PointValueType.Family.ANALOG))
                .contains("CAST(ts AS BIGINT)")
                .contains("WHERE tbname = ?")
                .endsWith("ORDER BY ts DESC LIMIT 1");
    }

    @Test
    void insertAnalogDaily_shouldUseDailyChildTableAndTags() {
        String sql = TdengineSqlBuilder.insertAnalogDaily(10001L, 2);

        assertThat(sql).startsWith("INSERT INTO bms_agg.d_10001 USING bms_agg.st_analog_1d TAGS (?, ?) VALUES");
        // 2 个标签参数 + 2 行 × 7 列参数
        assertThat(sql.chars().filter(ch -> ch == '?').count()).isEqualTo(2 + 2L * 7);
    }
}
