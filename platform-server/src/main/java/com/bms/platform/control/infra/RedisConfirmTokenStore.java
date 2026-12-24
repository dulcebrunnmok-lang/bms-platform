package com.bms.platform.control.infra;

import com.bms.platform.control.api.ControlErrorCode;
import com.bms.platform.control.app.ConfirmTokenPayload;
import com.bms.platform.control.app.ConfirmTokenStore;
import com.bms.platform.shared.error.BizException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 二次确认令牌的 Redis 实现：{@code ctl:confirm:{token}}，一次性使用（GETDEL）。
 */
public class RedisConfirmTokenStore implements ConfirmTokenStore {

    private static final String PREFIX = "ctl:confirm:";

    private final StringRedisTemplate redis;

    private final ObjectMapper objectMapper;

    public RedisConfirmTokenStore(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public String issue(ConfirmTokenPayload payload, Duration ttl) {
        String token = UUID.randomUUID().toString();
        try {
            redis.opsForValue().set(PREFIX + token, objectMapper.writeValueAsString(payload), ttl);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("二次确认令牌序列化失败", ex);
        } catch (DataAccessException ex) {
            throw unavailable();
        }
        return token;
    }

    @Override
    public Optional<ConfirmTokenPayload> consume(String token) {
        String json;
        try {
            json = redis.opsForValue().getAndDelete(PREFIX + token);
        } catch (DataAccessException ex) {
            throw unavailable();
        }
        if (json == null) {
            return Optional.empty();
        }
        try {
            ConfirmTokenPayload payload = objectMapper.readValue(json, ConfirmTokenPayload.class);
            return payload.expiresAt().isBefore(Instant.now()) ? Optional.empty() : Optional.of(payload);
        } catch (JsonProcessingException ex) {
            return Optional.empty();
        }
    }

    private static BizException unavailable() {
        return new BizException(ControlErrorCode.REDIS_UNAVAILABLE, "控制功能暂不可用：无法访问二次确认令牌（Redis）");
    }
}
