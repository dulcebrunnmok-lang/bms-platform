package com.bms.ingest.config;

import com.bms.ingest.app.ChangeEventPublisher;
import com.bms.ingest.app.DataIngestService;
import com.bms.ingest.app.GatewayOfflineScanner;
import com.bms.ingest.app.GatewayStatusStore;
import com.bms.ingest.app.IngestMetrics;
import com.bms.ingest.app.PointCatalog;
import com.bms.ingest.app.SnapshotStore;
import com.bms.ingest.app.StaleSweeper;
import com.bms.ingest.app.StatusIngestService;
import com.bms.ingest.infra.JdbcRecomputeQueue;
import com.bms.ingest.infra.PointMetadataRegistry;
import com.bms.ingest.infra.RedisChangeEventPublisher;
import com.bms.ingest.infra.RedisGatewayStatusStore;
import com.bms.ingest.infra.RedisSnapshotStore;
import com.bms.ingest.mqtt.MqttSchemaValidator;
import com.bms.ingest.mqtt.MqttUplinkTransport;
import com.bms.ingest.mqtt.UplinkCodec;
import com.bms.ingest.mqtt.UplinkHandler;
import com.bms.platform.timeseries.api.RecomputeQueue;
import com.bms.platform.timeseries.api.TimeSeriesRepository;
import com.bms.platform.timeseries.infra.TdengineTimeSeriesRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * 数据接入服务的装配（T23）。
 *
 * <p>两个数据源：{@code metadataDataSource}（PostgreSQL，点位/网关元数据只读 + 重算队列）、
 * {@code timeseriesDataSource}（TDengine，经 {@link TimeSeriesRepository} 写入）。
 */
@Configuration
@EnableConfigurationProperties(IngestProperties.class)
@EnableScheduling
public class IngestConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public DataSource metadataDataSource(IngestProperties properties) {
        return dataSource("metadata", properties.getMetadata().getJdbcUrl(),
                properties.getMetadata().getUsername(), properties.getMetadata().getPassword(), 8);
    }

    @Bean
    public DataSource timeseriesDataSource(IngestProperties properties) {
        return dataSource("timeseries", properties.getTimeseries().getJdbcUrl(),
                properties.getTimeseries().getUsername(), properties.getTimeseries().getPassword(), 16);
    }

    @Bean
    public PlatformTransactionManager transactionManager(@Qualifier("metadataDataSource") DataSource dataSource) {
        return new DataSourceTransactionManager(dataSource);
    }

    @Bean
    public PointCatalog pointCatalog(@Qualifier("metadataDataSource") DataSource dataSource) {
        return new PointMetadataRegistry(dataSource);
    }

    @Bean
    public RecomputeQueue recomputeQueue(@Qualifier("metadataDataSource") DataSource dataSource) {
        return new JdbcRecomputeQueue(dataSource);
    }

    @Bean
    public TimeSeriesRepository timeSeriesRepository(@Qualifier("timeseriesDataSource") DataSource dataSource,
            RecomputeQueue recomputeQueue) {
        return new TdengineTimeSeriesRepository(dataSource, recomputeQueue);
    }

    @Bean
    public SnapshotStore snapshotStore(StringRedisTemplate redis, ObjectMapper objectMapper,
            IngestProperties properties) {
        return new RedisSnapshotStore(redis, objectMapper, properties.getSnapshotBatchSize());
    }

    @Bean
    public ChangeEventPublisher changeEventPublisher(StringRedisTemplate redis, IngestProperties properties) {
        return new RedisChangeEventPublisher(redis, properties.getChangeStreamMaxLength());
    }

    @Bean
    public GatewayStatusStore gatewayStatusStore(StringRedisTemplate redis, ObjectMapper objectMapper) {
        return new RedisGatewayStatusStore(redis, objectMapper);
    }

    @Bean
    public IngestMetrics ingestMetrics(MeterRegistry registry) {
        return new IngestMetrics(registry);
    }

    @Bean
    public DataIngestService dataIngestService(PointCatalog pointCatalog, TimeSeriesRepository repository,
            SnapshotStore snapshotStore, ChangeEventPublisher eventPublisher, IngestMetrics metrics, Clock clock) {
        return new DataIngestService(pointCatalog, repository, snapshotStore, eventPublisher, metrics, clock);
    }

    @Bean
    public StatusIngestService statusIngestService(PointCatalog pointCatalog, GatewayStatusStore store,
            Clock clock) {
        return new StatusIngestService(pointCatalog, store, clock);
    }

    @Bean
    public StaleSweeper staleSweeper(SnapshotStore snapshotStore, PointCatalog pointCatalog,
            ChangeEventPublisher eventPublisher, IngestMetrics metrics) {
        return new StaleSweeper(snapshotStore, pointCatalog, eventPublisher, metrics);
    }

    @Bean
    public GatewayOfflineScanner gatewayOfflineScanner(GatewayStatusStore store, IngestMetrics metrics) {
        return new GatewayOfflineScanner(store, metrics);
    }

    @Bean
    public com.bms.ingest.app.IngestScheduling ingestScheduling(StaleSweeper staleSweeper,
            GatewayOfflineScanner offlineScanner, IngestProperties properties, Clock clock) {
        return new com.bms.ingest.app.IngestScheduling(staleSweeper, offlineScanner, properties, clock);
    }

    @Bean
    public UplinkCodec uplinkCodec(ObjectMapper objectMapper) {
        return new UplinkCodec(objectMapper, MqttSchemaValidator.fromClasspath(objectMapper));
    }

    @Bean
    public UplinkHandler uplinkHandler(UplinkCodec codec, DataIngestService dataIngestService,
            StatusIngestService statusIngestService, IngestMetrics metrics) {
        return new UplinkHandler(codec, dataIngestService, statusIngestService, metrics);
    }

    @Bean
    @ConditionalOnProperty(prefix = "bms.ingest.mqtt", name = "enabled", havingValue = "true",
            matchIfMissing = true)
    public MqttUplinkTransport mqttUplinkTransport(IngestProperties properties, UplinkHandler handler) {
        return new MqttUplinkTransport(properties, handler);
    }

    private static DataSource dataSource(String poolName, String url, String username, String password,
            int poolSize) {
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setPoolName(poolName);
        dataSource.setJdbcUrl(url);
        dataSource.setUsername(username);
        dataSource.setPassword(password);
        dataSource.setMaximumPoolSize(poolSize);
        if (url.startsWith("jdbc:TAOS")) {
            dataSource.setDriverClassName("com.taosdata.jdbc.rs.RestfulDriver");
        } else if (url.startsWith("jdbc:postgresql")) {
            dataSource.setDriverClassName("org.postgresql.Driver");
        }
        return dataSource;
    }
}
