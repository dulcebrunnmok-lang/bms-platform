package com.bms.platform.ops.infra;

import com.bms.platform.asset.api.GatewayHealthLookup;
import com.bms.platform.ops.app.PointQualitySampler;
import com.bms.platform.timeseries.api.QualityCodes;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * {@link PointQualitySampler} 的 Redis 实现：扫描 {@code rt:pt:*} 快照，按质量位统计。
 *
 * <p>为避免阻塞 Redis，单次最多扫描 {@value #MAX_KEYS} 个键；按网关过滤时直接读取
 * 该网关下点位的键。
 */
@Service
public class RedisPointQualitySampler implements PointQualitySampler {

    private static final String PREFIX = "rt:pt:";

    private static final int MAX_KEYS = 20000;

    private static final int BATCH = 500;

    private final StringRedisTemplate redis;

    private final ObjectMapper objectMapper;

    private final GatewayHealthLookup gatewayHealthLookup;

    public RedisPointQualitySampler(StringRedisTemplate redis, ObjectMapper objectMapper,
            GatewayHealthLookup gatewayHealthLookup) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.gatewayHealthLookup = gatewayHealthLookup;
    }

    @Override
    public QualitySample sample(long projectId, Long gatewayId) {
        List<String> values;
        if (gatewayId == null) {
            values = scanValues();
        } else {
            List<Long> pointIds = gatewayHealthLookup.pointIdsOfGateway(projectId, gatewayId);
            values = multiGet(pointIds);
        }
        int total = 0;
        int stale = 0;
        int commFail = 0;
        int outOfRange = 0;
        for (String json : values) {
            Integer quality = qualityOf(json);
            if (quality == null) {
                continue;
            }
            total += 1;
            if ((quality & QualityCodes.STALE) != 0) {
                stale += 1;
            }
            if ((quality & QualityCodes.COMM_FAIL) != 0) {
                commFail += 1;
            }
            if ((quality & QualityCodes.OUT_OF_RANGE) != 0) {
                outOfRange += 1;
            }
        }
        return new QualitySample(total, stale, commFail, outOfRange, OffsetDateTime.now(ZoneOffset.UTC));
    }

    private List<String> scanValues() {
        List<String> values = new ArrayList<>();
        ScanOptions options = ScanOptions.scanOptions().match(PREFIX + "*").count(1000).build();
        try (Cursor<String> cursor = redis.scan(options)) {
            List<String> keys = new ArrayList<>();
            while (cursor.hasNext() && values.size() < MAX_KEYS) {
                keys.add(cursor.next());
                if (keys.size() >= BATCH) {
                    values.addAll(nullSafe(redis.opsForValue().multiGet(keys)));
                    keys.clear();
                }
            }
            if (!keys.isEmpty()) {
                values.addAll(nullSafe(redis.opsForValue().multiGet(keys)));
            }
        }
        return values;
    }

    private List<String> multiGet(List<Long> pointIds) {
        List<String> values = new ArrayList<>();
        for (int offset = 0; offset < pointIds.size(); offset += BATCH) {
            List<String> keys = pointIds.subList(offset, Math.min(offset + BATCH, pointIds.size()))
                    .stream().map(id -> PREFIX + id).toList();
            values.addAll(nullSafe(redis.opsForValue().multiGet(keys)));
        }
        return values;
    }

    private static List<String> nullSafe(List<String> values) {
        return values == null ? List.of() : values.stream().filter(value -> value != null).toList();
    }

    private Integer qualityOf(String json) {
        try {
            JsonNode node = objectMapper.readTree(json);
            return node.has("q") ? node.get("q").asInt() : null;
        } catch (Exception ex) {
            return null;
        }
    }
}
