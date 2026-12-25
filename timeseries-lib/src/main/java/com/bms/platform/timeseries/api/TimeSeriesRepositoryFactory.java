package com.bms.platform.timeseries.api;

import com.bms.platform.timeseries.infra.InMemoryRecomputeQueue;
import com.bms.platform.timeseries.infra.TdengineEnergyUsageStore;
import com.bms.platform.timeseries.infra.TdengineTimeSeriesRepository;
import javax.sql.DataSource;

/**
 * {@link TimeSeriesRepository} 的装配入口。
 *
 * <p>TDengine 实现位于 {@code com.bms.platform.timeseries.infra}，其他模块只能引用本模块的
 * {@code api} 包（dev-conventions 2.1-1），因此用工厂方法对外提供实例，业务模块不直接依赖 infra。
 */
public final class TimeSeriesRepositoryFactory {

    private TimeSeriesRepositoryFactory() {
    }

    /**
     * 只读访问（M05 实时与历史查询）：本进程不会写入时序库，
     * 补传数据的重算入队由 M04 负责，这里使用进程内队列占位。
     */
    public static TimeSeriesRepository readOnly(DataSource dataSource) {
        return new TdengineTimeSeriesRepository(dataSource, new InMemoryRecomputeQueue());
    }

    /**
     * 单表小时用量的读写（M08 能耗计算）。
     *
     * <p>与 {@link TimeSeriesRepository} 分开装配，避免 M05 的只读连接被误用于写能耗结果。
     */
    public static EnergyUsageStore energyUsageStore(DataSource dataSource) {
        return new TdengineEnergyUsageStore(dataSource);
    }
}
