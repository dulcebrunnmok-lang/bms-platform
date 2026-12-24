package com.bms.ingest.infra;

import static org.assertj.core.api.Assertions.assertThat;

import com.bms.ingest.domain.GatewayRef;
import com.bms.ingest.domain.PointMeta;
import com.bms.platform.timeseries.api.PointValueType;
import java.util.Optional;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * T23 元数据加载用例：点位必须能沿“字段设备 → 通道”链路找到所属网关（domain-model 6），
 * 已删除的链路不参与接入。
 */
class PointMetadataRegistryTest {

    private JdbcTemplate jdbc;
    private PointMetadataRegistry registry;

    @BeforeEach
    void setUp() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:ingest_meta;MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("DROP ALL OBJECTS");
        jdbc.execute("CREATE TABLE project (id BIGINT PRIMARY KEY, code VARCHAR(32))");
        jdbc.execute("CREATE TABLE gateway (id BIGINT PRIMARY KEY, project_id BIGINT, code VARCHAR(32),"
                + " deleted BOOLEAN DEFAULT FALSE)");
        jdbc.execute("CREATE TABLE channel (id BIGINT PRIMARY KEY, project_id BIGINT, gateway_id BIGINT,"
                + " deleted BOOLEAN DEFAULT FALSE)");
        jdbc.execute("CREATE TABLE field_device (id BIGINT PRIMARY KEY, project_id BIGINT, channel_id BIGINT,"
                + " deleted BOOLEAN DEFAULT FALSE)");
        jdbc.execute("CREATE TABLE point (id BIGINT PRIMARY KEY, project_id BIGINT, value_type VARCHAR(16),"
                + " valid_min DOUBLE PRECISION, valid_max DOUBLE PRECISION, poll_s INT, heartbeat_s INT,"
                + " enabled BOOLEAN DEFAULT TRUE, field_device_id BIGINT, deleted BOOLEAN DEFAULT FALSE)");

        jdbc.update("INSERT INTO project (id, code) VALUES (1, 'BJ001')");
        jdbc.update("INSERT INTO gateway (id, project_id, code) VALUES (10, 1, 'GW01')");
        jdbc.update("INSERT INTO channel (id, project_id, gateway_id) VALUES (100, 1, 10)");
        jdbc.update("INSERT INTO channel (id, project_id, gateway_id, deleted) VALUES (101, 1, 10, TRUE)");
        jdbc.update("INSERT INTO field_device (id, project_id, channel_id) VALUES (1000, 1, 100)");
        jdbc.update("INSERT INTO field_device (id, project_id, channel_id) VALUES (1001, 1, 101)");
        jdbc.update("INSERT INTO point (id, project_id, value_type, valid_min, valid_max, poll_s, heartbeat_s,"
                + " enabled, field_device_id) VALUES (100001, 1, 'ANALOG', 0, 100, 5, 60, TRUE, 1000)");
        jdbc.update("INSERT INTO point (id, project_id, value_type, poll_s, heartbeat_s, enabled,"
                + " field_device_id) VALUES (100002, 1, 'DIGITAL', 5, 60, TRUE, 1001)");

        registry = new PointMetadataRegistry(dataSource);
    }

    @Test
    void refresh_shouldLoadPointsWithGatewayFromChannelChain() {
        registry.refresh();

        Optional<PointMeta> point = registry.point(100001);
        assertThat(point).isPresent();
        assertThat(point.get().gatewayId()).isEqualTo(10);
        assertThat(point.get().valueType()).isEqualTo(PointValueType.ANALOG);
        assertThat(point.get().outOfRange(120)).isTrue();
        assertThat(point.get().staleTimeoutMillis()).isEqualTo(120_000);
    }

    @Test
    void refresh_shouldIgnorePointsUnderDeletedChannel() {
        registry.refresh();

        assertThat(registry.point(100002)).isEmpty();
    }

    @Test
    void gateway_shouldResolveByProjectCodeAndGatewayCode() {
        registry.refresh();

        Optional<GatewayRef> gateway = registry.gateway("BJ001", "GW01");
        assertThat(gateway).isPresent();
        assertThat(gateway.get().id()).isEqualTo(10);
        assertThat(gateway.get().projectId()).isEqualTo(1);
        assertThat(registry.gateway("BJ001", "GW99")).isEmpty();
    }
}
