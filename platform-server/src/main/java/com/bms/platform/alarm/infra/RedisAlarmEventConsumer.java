package com.bms.platform.alarm.infra;

import com.bms.platform.alarm.app.AlarmEngine;
import com.bms.platform.alarm.app.AlarmRuleCache;
import com.bms.platform.alarm.app.PointChangeEvent;
import com.bms.platform.shared.tenant.TenantContext;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamListener;
import org.springframework.data.redis.stream.StreamMessageListenerContainer;
import org.springframework.data.redis.stream.StreamMessageListenerContainer.StreamMessageListenerContainerOptions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 告警引擎的事件消费者（domain-model 第 11 节）：消费 {@code ev:pt:{projectId}}。
 *
 * <p>所有节点共用消费者组 {@code alarm}，同一条变化事件只被一个节点处理，避免重复告警。
 */
@Service
@ConditionalOnProperty(name = "bms.alarm.consumer-enabled", havingValue = "true", matchIfMissing = true)
public class RedisAlarmEventConsumer implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(RedisAlarmEventConsumer.class);

    private static final String STREAM_PREFIX = "ev:pt:";

    private final StringRedisTemplate redis;

    private final AlarmRuleCache ruleCache;

    private final AlarmEngine engine;

    private final AlarmProperties properties;

    private final Map<Long, ProjectConsumer> consumers = new ConcurrentHashMap<>();

    public RedisAlarmEventConsumer(StringRedisTemplate redis, AlarmRuleCache ruleCache, AlarmEngine engine,
            AlarmProperties properties) {
        this.redis = redis;
        this.ruleCache = ruleCache;
        this.engine = engine;
        this.properties = properties;
    }

    /** 与规则缓存同步：只为有启用规则的项目创建消费者。 */
    @Scheduled(fixedDelayString = "${bms.alarm.consumer-sync-ms:30000}")
    public void sync() {
        if (!properties.isEnabled()) {
            return;
        }
        Set<Long> projects;
        try {
            projects = ruleCache.projects();
        } catch (RuntimeException ex) {
            log.warn("同步告警消费项目失败", ex);
            return;
        }
        for (Long projectId : projects) {
            consumers.computeIfAbsent(projectId, this::start);
        }
        for (Long projectId : consumers.keySet()) {
            if (!projects.contains(projectId)) {
                ProjectConsumer consumer = consumers.remove(projectId);
                if (consumer != null) {
                    consumer.close();
                    destroyGroup(projectId);
                }
            }
        }
    }

    private ProjectConsumer start(long projectId) {
        String key = STREAM_PREFIX + projectId;
        ensureGroup(key);
        RedisConnectionFactory connectionFactory = redis.getConnectionFactory();
        StreamMessageListenerContainerOptions<String, MapRecord<String, String, String>> options =
                StreamMessageListenerContainerOptions.builder()
                        .pollTimeout(Duration.ofMillis(200))
                        .build();
        StreamMessageListenerContainer<String, MapRecord<String, String, String>> container =
                StreamMessageListenerContainer.create(connectionFactory, options);
        StreamListener<String, MapRecord<String, String, String>> listener =
                record -> dispatch(projectId, record);
        container.receive(Consumer.from(properties.getGroup(), properties.getNodeId()),
                StreamOffset.create(key, ReadOffset.lastConsumed()), listener);
        container.start();
        log.info("启动告警事件消费 group={} projectId={}", properties.getGroup(), projectId);
        return new ProjectConsumer(container);
    }

    private void dispatch(long projectId, MapRecord<String, String, String> record) {
        Map<String, String> body = record.getValue();
        String rawPointId = body.get("pointId");
        if (rawPointId == null) {
            return;
        }
        try {
            PointChangeEvent change = new PointChangeEvent(Long.parseLong(rawPointId),
                    parseValue(body.get("v")), parseLong(body.get("ts")), (int) parseLong(body.get("q")));
            // 消费线程没有 HTTP 请求头，必须显式建立项目上下文，否则所有 mapper 查询都会失败。
            try (TenantContext.Scope ignored = TenantContext.useProject(projectId)) {
                engine.onChange(projectId, change);
            }
        } catch (RuntimeException ex) {
            log.warn("处理告警事件失败 projectId={} record={}", projectId, body, ex);
        }
    }

    private void ensureGroup(String key) {
        try {
            redis.execute((RedisCallback<String>) connection -> connection.streamCommands()
                    .xGroupCreate(key.getBytes(StandardCharsets.UTF_8), properties.getGroup(),
                            ReadOffset.latest(), true));
        } catch (RuntimeException ex) {
            log.debug("告警消费者组已存在 group={} stream={}", properties.getGroup(), key);
        }
    }

    private void destroyGroup(long projectId) {
        try {
            redis.opsForStream().destroyGroup(STREAM_PREFIX + projectId, properties.getGroup());
        } catch (RuntimeException ex) {
            log.debug("删除告警消费者组失败 projectId={}", projectId);
        }
    }

    @Override
    public void close() {
        for (Long projectId : consumers.keySet()) {
            ProjectConsumer consumer = consumers.remove(projectId);
            if (consumer != null) {
                consumer.close();
            }
        }
    }

    private static Double parseValue(String raw) {
        if (raw == null || "null".equals(raw)) {
            return null;
        }
        try {
            return Double.valueOf(raw);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static long parseLong(String raw) {
        if (raw == null) {
            return 0L;
        }
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private static final class ProjectConsumer implements AutoCloseable {

        private final StreamMessageListenerContainer<String, MapRecord<String, String, String>> container;

        private ProjectConsumer(
                StreamMessageListenerContainer<String, MapRecord<String, String, String>> container) {
            this.container = container;
        }

        @Override
        public void close() {
            container.stop();
        }
    }
}
