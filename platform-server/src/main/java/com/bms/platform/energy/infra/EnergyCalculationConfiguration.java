package com.bms.platform.energy.infra;

import com.bms.platform.energy.app.CalculationLock;
import com.bms.platform.timeseries.api.EnergyUsageStore;
import com.bms.platform.timeseries.api.TimeSeriesRepositoryFactory;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * M08 计算引擎的装配：小时用量存储、计算锁。
 *
 * <p>TDengine 连接池包装成独立的类型，避免多暴露一个 {@link DataSource} Bean
 * 影响 MyBatis 的单数据源自动装配（与 M05 的处理一致）。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(EnergyCalculationProperties.class)
public class EnergyCalculationConfiguration {

    @Bean(destroyMethod = "close")
    public EnergyTimeseriesDataSource energyTimeseriesDataSource(EnergyCalculationProperties properties) {
        return new EnergyTimeseriesDataSource(properties.getTimeseries());
    }

    @Bean
    public EnergyUsageStore energyUsageStore(EnergyTimeseriesDataSource energyTimeseriesDataSource) {
        return TimeSeriesRepositoryFactory.energyUsageStore(energyTimeseriesDataSource.unwrap());
    }

    @Bean
    public CalculationLock calculationLock(StringRedisTemplate redis) {
        return new RedisCalculationLock(redis);
    }

    /** 包装 TDengine 连接池，避免它以 DataSource 类型参与主数据源的自动装配。 */
    public static final class EnergyTimeseriesDataSource implements AutoCloseable {

        private final HikariDataSource dataSource;

        private EnergyTimeseriesDataSource(EnergyCalculationProperties.Timeseries properties) {
            HikariDataSource pool = new HikariDataSource();
            pool.setPoolName("timeseries-energy");
            pool.setJdbcUrl(properties.getJdbcUrl());
            pool.setUsername(properties.getUsername());
            pool.setPassword(properties.getPassword());
            pool.setMaximumPoolSize(4);
            pool.setMinimumIdle(0);
            if (properties.getJdbcUrl().startsWith("jdbc:TAOS")) {
                pool.setDriverClassName("com.taosdata.jdbc.rs.RestfulDriver");
            }
            this.dataSource = pool;
        }

        public DataSource unwrap() {
            return dataSource;
        }

        @Override
        public void close() throws SQLException {
            dataSource.close();
        }
    }
}
