package com.bms.ingest.mqtt;

import com.bms.ingest.app.DataIngestService;
import com.bms.ingest.app.IngestMetrics;
import com.bms.ingest.app.StatusIngestService;
import com.bms.ingest.domain.ParsedTopic;
import java.time.Duration;
import java.util.Locale;

/**
 * 上行消息分发：主题解析 → 契约校验 → 写库（mqtt-protocol.md 2、4、5）。
 *
 * <p>非法消息（主题、JSON、Schema）计入 {@code ingest_dropped_total} 并正常返回，让 MQTT 客户端 ACK；
 * 写库失败等可恢复故障向上抛出，由客户端保持未 ACK，等 Broker 重投（保证至少一次）。
 */
public class UplinkHandler {

    private final TopicParser topicParser;
    private final UplinkCodec codec;
    private final DataIngestService dataIngestService;
    private final StatusIngestService statusIngestService;
    private final IngestMetrics metrics;

    public UplinkHandler(UplinkCodec codec, DataIngestService dataIngestService,
            StatusIngestService statusIngestService, IngestMetrics metrics) {
        this(new TopicParser(), codec, dataIngestService, statusIngestService, metrics);
    }

    public UplinkHandler(TopicParser topicParser, UplinkCodec codec, DataIngestService dataIngestService,
            StatusIngestService statusIngestService, IngestMetrics metrics) {
        this.topicParser = topicParser;
        this.codec = codec;
        this.dataIngestService = dataIngestService;
        this.statusIngestService = statusIngestService;
        this.metrics = metrics;
    }

    public void handle(String topic, byte[] payload) {
        ParsedTopic parsed;
        try {
            parsed = topicParser.parse(topic);
        } catch (IllegalArgumentException ex) {
            metrics.dropped("BAD_TOPIC", 1);
            return;
        }
        long startNanos = System.nanoTime();
        try {
            switch (parsed.kind()) {
                case DATA -> dataIngestService.ingest(parsed, codec.parseData(payload));
                case STATUS -> statusIngestService.ingest(parsed, codec.parseStatus(payload));
            }
        } catch (InvalidUplinkException ex) {
            metrics.dropped(ex.reason(), 1);
        } finally {
            metrics.recordLatency(parsed.kind().name().toLowerCase(Locale.ROOT),
                    Duration.ofNanos(System.nanoTime() - startNanos));
        }
    }
}
