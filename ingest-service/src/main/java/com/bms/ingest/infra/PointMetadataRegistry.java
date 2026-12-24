package com.bms.ingest.infra;

import com.bms.ingest.app.PointCatalog;
import com.bms.ingest.domain.GatewayRef;
import com.bms.ingest.domain.PointMeta;
import com.bms.platform.timeseries.api.PointValueType;
import jakarta.annotation.PostConstruct;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 点位与网关元数据缓存（PostgreSQL 只读）。
 *
 * <p>M04 是高频链路，不能为每条消息查库；启动时全量加载（5 万点约数 MB），
 * 之后按 {@code bms.ingest.catalog-refresh-interval} 刷新。刷新失败保留上一次缓存，
 * 保证数据库抖动不会中断数据接入。
 */
public class PointMetadataRegistry implements PointCatalog {

    private static final Logger log = LoggerFactory.getLogger(PointMetadataRegistry.class);

    private static final String POINT_SQL = """
            SELECT p.id, p.project_id, p.value_type, p.valid_min, p.valid_max,
                   p.poll_s, p.heartbeat_s, p.enabled, c.gateway_id
            FROM point p
            JOIN field_device d ON d.id = p.field_device_id AND d.deleted = FALSE
            JOIN channel c ON c.id = d.channel_id AND c.deleted = FALSE
            WHERE p.deleted = FALSE
            """;

    private static final String GATEWAY_SQL = """
            SELECT g.id, g.project_id, g.code AS gateway_code, pr.code AS project_code
            FROM gateway g
            JOIN project pr ON pr.id = g.project_id
            WHERE g.deleted = FALSE
            """;

    private final JdbcTemplate jdbcTemplate;

    private volatile Map<Long, PointMeta> points = Map.of();

    private volatile Map<String, GatewayRef> gateways = Map.of();

    public PointMetadataRegistry(DataSource metadataDataSource) {
        this.jdbcTemplate = new JdbcTemplate(metadataDataSource);
    }

    @PostConstruct
    public void init() {
        refreshQuietly();
    }

    @Scheduled(fixedDelayString = "${bms.ingest.catalog-refresh-interval:30s}")
    public void refreshQuietly() {
        try {
            refresh();
        } catch (RuntimeException ex) {
            log.warn("刷新点位元数据失败，继续使用上一次缓存：{}", ex.getMessage());
        }
    }

    /** 全量重载；供定时任务与测试直接调用。 */
    public void refresh() {
        List<PointMeta> loadedPoints = jdbcTemplate.query(POINT_SQL, (rs, rowNum) -> new PointMeta(
                rs.getLong("id"),
                rs.getLong("project_id"),
                rs.getLong("gateway_id"),
                PointValueType.valueOf(rs.getString("value_type")),
                (Double) rs.getObject("valid_min"),
                (Double) rs.getObject("valid_max"),
                (Integer) rs.getObject("poll_s"),
                (Integer) rs.getObject("heartbeat_s"),
                rs.getBoolean("enabled")));
        Map<Long, PointMeta> newPoints = new HashMap<>(loadedPoints.size() * 2);
        for (PointMeta point : loadedPoints) {
            newPoints.put(point.pointId(), point);
        }

        List<GatewayRef> loadedGateways = jdbcTemplate.query(GATEWAY_SQL, (rs, rowNum) -> new GatewayRef(
                rs.getLong("id"),
                rs.getLong("project_id"),
                rs.getString("project_code"),
                rs.getString("gateway_code")));
        Map<String, GatewayRef> newGateways = new HashMap<>(loadedGateways.size() * 2);
        for (GatewayRef gateway : loadedGateways) {
            newGateways.put(key(gateway.projectCode(), gateway.gatewayCode()), gateway);
        }

        points = Map.copyOf(newPoints);
        gateways = Map.copyOf(newGateways);
        log.info("点位元数据已刷新：点位 {} 个，网关 {} 个", newPoints.size(), newGateways.size());
    }

    @Override
    public Optional<PointMeta> point(long pointId) {
        return Optional.ofNullable(points.get(pointId));
    }

    @Override
    public Optional<GatewayRef> gateway(String projectCode, String gatewayCode) {
        return Optional.ofNullable(gateways.get(key(projectCode, gatewayCode)));
    }

    private static String key(String projectCode, String gatewayCode) {
        return projectCode + '\u0000' + gatewayCode;
    }
}
