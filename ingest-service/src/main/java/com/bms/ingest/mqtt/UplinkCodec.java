package com.bms.ingest.mqtt;

import com.bms.ingest.domain.ChannelStatus;
import com.bms.ingest.domain.DataMessage;
import com.bms.ingest.domain.GatewayStatus;
import com.bms.ingest.domain.Reading;
import com.bms.ingest.domain.StatusMessage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;

/**
 * 上行消息解码（mqtt-protocol.md 3、4、5）：先按契约校验，再转换为领域对象。
 *
 * <p>消费方必须忽略未知字段（mqtt-protocol.md 3），因此这里只按需读取字段，
 * 不要求消息里没有额外字段（Schema 也声明了 {@code additionalProperties: true}）。
 */
public final class UplinkCodec {

    private final ObjectMapper mapper;
    private final MqttSchemaValidator validator;

    public UplinkCodec(ObjectMapper mapper, MqttSchemaValidator validator) {
        this.mapper = mapper;
        this.validator = validator;
    }

    public DataMessage parseData(byte[] payload) {
        JsonNode root = readAndValidate("data", payload);
        JsonNode body = root.get("body");
        JsonNode points = body.get("pts");
        List<Reading> readings = new ArrayList<>(points.size());
        for (JsonNode point : points) {
            JsonNode valueNode = point.get(2);
            Double value = valueNode == null || valueNode.isNull() ? null : valueNode.asDouble();
            readings.add(new Reading(point.get(0).asLong(), point.get(1).asLong(), value, point.get(3).asInt()));
        }
        return new DataMessage(text(root, "mid"), root.get("ts").asLong(),
                body.get("cfgVer").asInt(), body.get("bf").asBoolean(), readings);
    }

    public StatusMessage parseStatus(byte[] payload) {
        JsonNode root = readAndValidate("status", payload);
        JsonNode body = root.get("body");
        List<ChannelStatus> channels = new ArrayList<>();
        JsonNode channelsNode = body.get("channels");
        if (channelsNode != null && channelsNode.isArray()) {
            for (JsonNode channel : channelsNode) {
                channels.add(new ChannelStatus(
                        channel.get("id").asLong(),
                        text(channel, "state"),
                        intOrNull(channel, "devOk"),
                        intOrNull(channel, "devFail"),
                        intOrNull(channel, "pollCycleMs")));
            }
        }
        GatewayStatus status = new GatewayStatus(
                text(body, "state"),
                text(body, "reason"),
                text(body, "swVer"),
                longOrNull(body, "appliedCfgVer"),
                longOrNull(body, "clockOffsetMs"),
                longOrNull(body, "uptimeS"),
                doubleOrNull(body, "cpuPct"),
                doubleOrNull(body, "memPct"),
                doubleOrNull(body, "diskPct"),
                longOrNull(body, "backlog"),
                channels);
        return new StatusMessage(text(root, "mid"), root.get("ts").asLong(), status);
    }

    private JsonNode readAndValidate(String type, byte[] payload) {
        JsonNode root;
        try {
            root = mapper.readTree(payload);
        } catch (java.io.IOException ex) {
            throw new InvalidUplinkException(InvalidUplinkException.INVALID_JSON, "上行消息不是合法 JSON", ex);
        }
        List<String> violations = validator.validate(type, root);
        if (!violations.isEmpty()) {
            throw new InvalidUplinkException(InvalidUplinkException.SCHEMA_VIOLATION,
                    "不符合 " + type + " 契约：" + String.join("; ", violations));
        }
        return root;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static Long longOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asLong();
    }

    private static Integer intOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asInt();
    }

    private static Double doubleOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asDouble();
    }
}
