package com.bms.ingest.app;

import com.bms.ingest.domain.PointChange;
import java.util.List;

/**
 * 点位变化事件发布入口（domain-model 第 11 节）：Stream {@code ev:pt:{projectId}}。
 *
 * <p>消费者是 M07 告警（消费者组 {@code alarm}）与 M05 推送（消费者组 {@code push}），
 * 两者都必须幂等（dev-conventions 3.3）。
 */
public interface ChangeEventPublisher {

    void publish(long projectId, List<PointChange> changes);
}
