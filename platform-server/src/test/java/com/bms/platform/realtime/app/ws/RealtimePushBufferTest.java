package com.bms.platform.realtime.app.ws;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 500 ms 合并推送（api-design.md 5.2）：同一点位多次变化只推送最后一个值。
 */
class RealtimePushBufferTest {

    private static final long USER_ID = 1001L;

    private RealtimeSubscriptionRegistry registry;

    private RecordingPushChannel channel;

    private RealtimePushBuffer buffer;

    private RealtimePrincipal principal;

    @BeforeEach
    void setUp() {
        registry = new RealtimeSubscriptionRegistry();
        channel = new RecordingPushChannel();
        buffer = new RealtimePushBuffer(registry, channel);
        principal = new RealtimePrincipal(USER_ID, 1L, "s1", Instant.now().plusSeconds(600),
                List.of("rt:value:read"));
        registry.registerConnection(principal);
    }

    @Test
    void merge_shouldKeepOnlyLastValueOfSamePointWithinWindow() {
        registry.subscribe(principal, "v1", Set.of(1L));

        buffer.merge("s1", "v1", new RtItem("1", 1000L, 20.0D, 0));
        buffer.merge("s1", "v1", new RtItem("1", 2000L, 21.5D, 0));

        assertThat(buffer.flush()).isEqualTo(1);
        assertThat(channel.messages).containsExactly(
                new RtPushMessage("v1", List.of(new RtItem("1", 2000L, 21.5D, 0))));
        // 推送后缓冲清空
        assertThat(buffer.flush()).isZero();
    }

    @Test
    void flush_shouldSendEachViewSeparately() {
        registry.subscribe(principal, "v1", Set.of(1L));
        registry.subscribe(principal, "v2", Set.of(2L));

        buffer.merge("s1", "v1", new RtItem("1", 1000L, 20.0D, 0));
        buffer.merge("s1", "v2", new RtItem("2", 1000L, 1.0D, 0));

        assertThat(buffer.flush()).isEqualTo(2);
        assertThat(channel.messages).hasSize(2);
        assertThat(channel.messages).extracting(RtPushMessage::viewId).containsExactlyInAnyOrder("v1", "v2");
    }

    @Test
    void flush_shouldDropBufferWhenConnectionIsGone() {
        registry.subscribe(principal, "v1", Set.of(1L));
        buffer.merge("s1", "v1", new RtItem("1", 1000L, 20.0D, 0));

        registry.removeConnection("s1");

        assertThat(buffer.flush()).isZero();
        assertThat(channel.messages).isEmpty();
    }

    @Test
    void removeView_shouldDropOnlyThatView() {
        registry.subscribe(principal, "v1", Set.of(1L));
        registry.subscribe(principal, "v2", Set.of(2L));
        buffer.merge("s1", "v1", new RtItem("1", 1000L, 20.0D, 0));
        buffer.merge("s1", "v2", new RtItem("2", 1000L, 1.0D, 0));

        buffer.removeView("s1", "v1");

        assertThat(buffer.pendingViews("s1")).isEqualTo(1);
        assertThat(buffer.flush()).isEqualTo(1);
        assertThat(channel.messages).extracting(RtPushMessage::viewId).containsExactly("v2");
    }

    /** 记录推送内容的内存实现。 */
    static final class RecordingPushChannel implements RealtimePushChannel {

        private final List<Object> payloads = new ArrayList<>();

        private final List<RtPushMessage> messages = new ArrayList<>();

        @Override
        public void pushToUser(long userId, Object payload) {
            payloads.add(payload);
            if (payload instanceof RtPushMessage message) {
                messages.add(message);
            }
        }
    }
}
