package com.bms.ingest.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.ingest.domain.DataMessage;
import com.bms.ingest.domain.MessageKind;
import com.bms.ingest.domain.ParsedTopic;
import com.bms.ingest.domain.StatusMessage;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * T23 契约校验测试：上行消息必须符合 contracts/mqtt，主题必须符合 {p}/{gw}/{kind}。
 */
class UplinkCodecTest {

    private static final String MID = "01J8Z3K7Q9ABCDEFGHJKMNPQR0";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final UplinkCodec codec = new UplinkCodec(objectMapper,
            MqttSchemaValidator.fromClasspath(objectMapper));

    @Test
    void parseData_whenValid_shouldDecodeAllReadings() {
        DataMessage message = codec.parseData(bytes("""
                {"v":1,"mid":"%s","ts":1735689600123,"type":"data",
                 "body":{"cfgVer":42,"bf":false,
                         "pts":[[100001,1735689600000,23.5,0],[100002,1735689600000,null,2]]}}
                """.formatted(MID)));

        assertThat(message.mid()).isEqualTo(MID);
        assertThat(message.cfgVer()).isEqualTo(42);
        assertThat(message.backfill()).isFalse();
        assertThat(message.points()).hasSize(2);
        assertThat(message.points().get(0).value()).isEqualTo(23.5);
        assertThat(message.points().get(1).value()).isNull();
        assertThat(message.points().get(1).quality()).isEqualTo(2);
    }

    @Test
    void parseData_whenPointTupleTooShort_shouldRejectBySchema() {
        assertThatThrownBy(() -> codec.parseData(bytes("""
                {"v":1,"mid":"%s","ts":1,"type":"data","body":{"cfgVer":1,"bf":false,"pts":[[1,2,3]]}}
                """.formatted(MID))))
                .isInstanceOfSatisfying(InvalidUplinkException.class,
                        ex -> assertThat(ex.reason()).isEqualTo(InvalidUplinkException.SCHEMA_VIOLATION));
    }

    @Test
    void parseData_whenInvalidJson_shouldRejectAsInvalidJson() {
        assertThatThrownBy(() -> codec.parseData(bytes("{not json")))
                .isInstanceOfSatisfying(InvalidUplinkException.class,
                        ex -> assertThat(ex.reason()).isEqualTo(InvalidUplinkException.INVALID_JSON));
    }

    @Test
    void parseStatus_whenHeartbeat_shouldDecodeMetricsAndChannels() {
        StatusMessage message = codec.parseStatus(bytes("""
                {"v":1,"mid":"%s","ts":1735689600123,"type":"status",
                 "body":{"state":"ONLINE","swVer":"1.0.3","appliedCfgVer":42,"clockOffsetMs":-35,
                         "uptimeS":86400,"cpuPct":12.5,"memPct":41.0,"diskPct":23.0,"backlog":7,
                         "channels":[{"id":2001,"state":"OK","devOk":18,"devFail":1,"pollCycleMs":4200}]}}
                """.formatted(MID)));

        assertThat(message.status().state()).isEqualTo("ONLINE");
        assertThat(message.status().clockOffsetMs()).isEqualTo(-35L);
        assertThat(message.status().backlog()).isEqualTo(7L);
        assertThat(message.status().channels()).singleElement()
                .satisfies(channel -> assertThat(channel.pollCycleMs()).isEqualTo(4200));
    }

    @Test
    void parseStatus_whenStateMissing_shouldRejectBySchema() {
        assertThatThrownBy(() -> codec.parseStatus(bytes("""
                {"v":1,"mid":"%s","ts":1,"type":"status","body":{"reason":"LWT"}}
                """.formatted(MID))))
                .isInstanceOfSatisfying(InvalidUplinkException.class,
                        ex -> assertThat(ex.reason()).isEqualTo(InvalidUplinkException.SCHEMA_VIOLATION));
    }

    @Test
    void parseTopic_whenSharedSubscriptionPrefix_shouldStripGroup() {
        ParsedTopic topic = new TopicParser().parse("$share/ingest/BJ001/GW01/data");

        assertThat(topic.projectCode()).isEqualTo("BJ001");
        assertThat(topic.gatewayCode()).isEqualTo("GW01");
        assertThat(topic.kind()).isEqualTo(MessageKind.DATA);
    }

    @Test
    void parseTopic_whenConsumedKind_shouldReject() {
        assertThatThrownBy(() -> new TopicParser().parse("BJ001/GW01/cmd/ack"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static byte[] bytes(String payload) {
        return payload.getBytes(StandardCharsets.UTF_8);
    }
}
