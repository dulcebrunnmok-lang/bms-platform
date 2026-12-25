package com.bms.platform.timeseries.infra;

import com.bms.platform.timeseries.api.EnergyHour;
import com.bms.platform.timeseries.api.EnergyUsageStore;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * TDengine {@code st_energy_1h} 的写入与查询（domain-model.md 10.3）。
 *
 * <p>自动建表写入保证同一个 {@code meter_id} 只有一个子表；同一小时重复写入时
 * TDengine 以最后一条为准，因此重算天然幂等。
 */
public class TdengineEnergyUsageStore implements EnergyUsageStore {

    /** 单条 INSERT 的最大行数（dev-conventions.md 3.2）。 */
    static final int MAX_ROWS_PER_INSERT = 1000;

    private final JdbcTemplate jdbcTemplate;

    public TdengineEnergyUsageStore(DataSource dataSource) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    @Override
    public void writeHourly(long projectId, long meterId, List<EnergyHour> hours) {
        if (hours.isEmpty()) {
            return;
        }
        for (int offset = 0; offset < hours.size(); offset += MAX_ROWS_PER_INSERT) {
            List<EnergyHour> chunk = hours.subList(offset, Math.min(offset + MAX_ROWS_PER_INSERT, hours.size()));
            List<Object> params = new ArrayList<>(2 + chunk.size() * 3);
            params.add(projectId);
            params.add(meterId);
            for (EnergyHour hour : chunk) {
                params.add(new Timestamp(hour.hourStartMillis()));
                params.add(hour.usage());
                params.add(hour.quality());
            }
            jdbcTemplate.update(TdengineSqlBuilder.insertEnergyHourly(meterId, chunk.size()), params.toArray());
        }
    }

    @Override
    public List<EnergyHour> queryHourly(long meterId, long fromMillis, long toMillis) {
        return jdbcTemplate.query(TdengineSqlBuilder.selectEnergyHourly(),
                (rs, rowNum) -> new EnergyHour(
                        rs.getTimestamp(1).getTime(),
                        rs.getDouble(2),
                        rs.getInt(3)),
                TdengineSqlBuilder.energyChildTable(meterId),
                new Timestamp(fromMillis),
                new Timestamp(toMillis));
    }
}
