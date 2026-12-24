package com.bms.ingest.infra;

import com.bms.ingest.app.ChangeEventPublisher;
import com.bms.ingest.domain.PointChange;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.redis.connection.RedisStreamCommands.XAddOptions;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 变化事件的 Redis Stream 实现（domain-model 第 11 节）：{@code ev:pt:{projectId}}。
 *
 * <p>字段：{@code pointId}、{@code v}、{@code ts}、{@code q}、{@code prev}（首个值为 null 时不带）。
 * 使用近似长度裁剪控制内存，消费者为 M07 告警与 M05 推送（消费者组不同，互不影响）。
 */
public class RedisChangeEventPublisher implements ChangeEventPublisher {

    private static final String PREFIX = "ev:pt:";

    private final StringRedisTemplate redis;
    private final long maxLength;

    public RedisChangeEventPublisher(StringRedisTemplate redis, long maxLength) {
        this.redis = redis;
        this.maxLength = maxLength;
    }

    @Override
    public void publish(long projectId, List<PointChange> changes) {
        if (changes.isEmpty()) {
            return;
        }
        byte[] key = bytes(PREFIX + projectId);
        XAddOptions options = XAddOptions.maxlen(maxLength).approximateTrimming(true);
        redis.executePipelined((RedisCallback<Object>) connection -> {
            for (PointChange change : changes) {
                MapRecord<byte[], byte[], byte[]> record =
                        StreamRecords.mapBacked(fields(change)).withStreamKey(key);
                connection.streamCommands().xAdd(record, options);
            }
            return null;
        });
    }

    private static Map<byte[], byte[]> fields(PointChange change) {
        Map<byte[], byte[]> fields = new LinkedHashMap<>();
        fields.put(bytes("pointId"), bytes(Long.toString(change.pointId())));
        fields.put(bytes("v"), value(change.value()));
        fields.put(bytes("ts"), bytes(Long.toString(change.tsMillis())));
        fields.put(bytes("q"), bytes(Integer.toString(change.quality())));
        if (change.hasPrevious()) {
            fields.put(bytes("prev"), value(change.previousValue()));
        }
        return fields;
    }

    /** Redis Stream 字段只能是字符串；null 与 “没有上一个值” 用不同字段区分。 */
    private static byte[] value(Double value) {
        return bytes(value == null ? "null" : value.toString());
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
