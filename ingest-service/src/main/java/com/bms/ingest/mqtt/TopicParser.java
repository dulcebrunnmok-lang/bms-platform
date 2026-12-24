package com.bms.ingest.mqtt;

import com.bms.ingest.domain.MessageKind;
import com.bms.ingest.domain.ParsedTopic;

/**
 * 主题解析（mqtt-protocol.md 第 2 节）：{@code {p}/{gw}/{kind}}。
 *
 * <p>共享订阅 {@code $share/ingest/...} 由 Broker 去掉前缀后投递，这里仍兼容带前缀的形式，
 * 保证不同 Broker 的实现差异不影响接入。
 */
public final class TopicParser {

    private static final String SHARED_PREFIX = "$share/";

    public ParsedTopic parse(String topic) {
        String normalized = topic;
        if (normalized != null && normalized.startsWith(SHARED_PREFIX)) {
            int groupEnd = normalized.indexOf('/', SHARED_PREFIX.length());
            if (groupEnd <= 0) {
                throw new IllegalArgumentException("非法共享订阅主题：" + topic);
            }
            normalized = normalized.substring(groupEnd + 1);
        }
        String[] parts = normalized == null ? new String[0] : normalized.split("/", -1);
        if (parts.length != 3 || parts[0].isBlank() || parts[1].isBlank()) {
            throw new IllegalArgumentException("非法主题：" + topic);
        }
        MessageKind kind = switch (parts[2]) {
            case "data" -> MessageKind.DATA;
            case "status" -> MessageKind.STATUS;
            default -> throw new IllegalArgumentException("M04 不消费该主题：" + topic);
        };
        return new ParsedTopic(parts[0], parts[1], kind);
    }
}
