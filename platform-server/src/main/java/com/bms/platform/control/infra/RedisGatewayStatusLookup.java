package com.bms.platform.control.infra;

import com.bms.platform.control.api.ControlErrorCode;
import com.bms.platform.control.app.GatewayStatusLookup;
import com.bms.platform.shared.error.BizException;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 网关在线状态的 Redis 读取（domain-model 第 11 节：{@code rt:gw:{gatewayId}} 哈希的 status 字段）。
 */
public class RedisGatewayStatusLookup implements GatewayStatusLookup {

    private static final String PREFIX = "rt:gw:";

    private final StringRedisTemplate redis;

    public RedisGatewayStatusLookup(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean isOnline(long gatewayId) {
        Object status;
        try {
            status = redis.opsForHash().get(PREFIX + gatewayId, "status");
        } catch (DataAccessException ex) {
            throw new BizException(ControlErrorCode.REDIS_UNAVAILABLE,
                    "控制功能暂不可用：无法读取网关状态（Redis）");
        }
        return status != null && "ONLINE".equalsIgnoreCase(status.toString());
    }
}
