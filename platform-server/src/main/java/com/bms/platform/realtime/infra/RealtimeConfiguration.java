package com.bms.platform.realtime.infra;

import com.bms.platform.iam.api.DataScopeService;
import com.bms.platform.realtime.app.CsvExportStorage;
import com.bms.platform.realtime.app.RealtimeSnapshotReader;
import com.bms.platform.realtime.app.ws.RealtimeEventConsumer;
import com.bms.platform.realtime.app.ws.RealtimePushBuffer;
import com.bms.platform.realtime.app.ws.RealtimePushChannel;
import com.bms.platform.realtime.app.ws.RealtimeSubscriptionRegistry;
import com.bms.platform.realtime.infra.ws.RedisRealtimeEventConsumer;
import com.bms.platform.realtime.infra.ws.StompConnectAuthInterceptor;
import com.bms.platform.realtime.infra.ws.StompRealtimePushChannel;
import com.bms.platform.timeseries.api.TimeSeriesRepository;
import com.bms.platform.timeseries.api.TimeSeriesRepositoryFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * M05 的装配：TDengine 只读连接、Redis 快照读取、CSV 导出目录。
 *
 * <p>TDengine 的 {@link HikariDataSource} 故意不注册为 {@link DataSource} Bean：
 * 平台主数据源由 Spring Boot 自动装配，多暴露一个 DataSource Bean 会让 MyBatis 的
 * 单数据源自动配置失效。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(RealtimeProperties.class)
@EnableScheduling
public class RealtimeConfiguration {

    @Bean(destroyMethod = "close")
    public TimeseriesDataSource timeseriesDataSource(RealtimeProperties properties) {
        return new TimeseriesDataSource(properties.getTimeseries());
    }

    @Bean
    public TimeSeriesRepository timeSeriesRepository(TimeseriesDataSource timeseriesDataSource) {
        // M05 只读：写入重算队列由 M04 负责
        return TimeSeriesRepositoryFactory.readOnly(timeseriesDataSource.unwrap());
    }

    @Bean
    public RealtimeSnapshotReader realtimeSnapshotReader(StringRedisTemplate redis, ObjectMapper objectMapper,
            RealtimeProperties properties) {
        return new RedisRealtimeSnapshotReader(redis, objectMapper, properties.getSnapshotBatchSize());
    }

    @Bean
    public CsvExportStorage csvExportStorage(RealtimeProperties properties) {
        return new LocalCsvExportStorage(properties.getExportDir());
    }

    @Bean
    public RealtimePushChannel realtimePushChannel(SimpMessagingTemplate messagingTemplate) {
        return new StompRealtimePushChannel(messagingTemplate);
    }

    @Bean
    public StompConnectAuthInterceptor stompConnectAuthInterceptor(JwtDecoder jwtDecoder,
            DataScopeService dataScopeService, RealtimeSubscriptionRegistry registry) {
        return new StompConnectAuthInterceptor(jwtDecoder, dataScopeService, registry);
    }

    @Bean
    public RealtimeEventConsumer realtimeEventConsumer(StringRedisTemplate redis,
            RealtimeSubscriptionRegistry registry, RealtimePushBuffer pushBuffer, RealtimeProperties properties) {
        return new RedisRealtimeEventConsumer(redis, registry, pushBuffer, properties.getPush());
    }

    /** 包装 TDengine 连接池，避免它以 DataSource 类型参与主数据源的自动装配。 */
    public static final class TimeseriesDataSource implements AutoCloseable {

        private final HikariDataSource dataSource;

        private TimeseriesDataSource(RealtimeProperties.Timeseries properties) {
            HikariDataSource pool = new HikariDataSource();
            pool.setPoolName("timeseries-read");
            pool.setJdbcUrl(properties.getJdbcUrl());
            pool.setUsername(properties.getUsername());
            pool.setPassword(properties.getPassword());
            pool.setMaximumPoolSize(8);
            // 按需建连：查询接口冷启动时不应因为 TDengine 不可用而阻塞平台启动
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
