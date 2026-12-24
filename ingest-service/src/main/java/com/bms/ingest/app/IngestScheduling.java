package com.bms.ingest.app;

import com.bms.ingest.config.IngestProperties;
import java.time.Clock;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 定时任务编排：STALE 扫描与网关离线判定（domain-model 7.3、mqtt-protocol.md 5.2）。
 *
 * <p>两个任务都是幂等的全量扫描，多实例同时执行不会产生错误结果（写入同样的质量码与状态）。
 */
public class IngestScheduling {

    private final StaleSweeper staleSweeper;
    private final GatewayOfflineScanner offlineScanner;
    private final IngestProperties properties;
    private final Clock clock;

    public IngestScheduling(StaleSweeper staleSweeper, GatewayOfflineScanner offlineScanner,
            IngestProperties properties, Clock clock) {
        this.staleSweeper = staleSweeper;
        this.offlineScanner = offlineScanner;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${bms.ingest.stale-scan-interval:30s}")
    public void sweepStale() {
        staleSweeper.sweep(clock.millis());
    }

    @Scheduled(fixedDelayString = "${bms.ingest.gateway-scan-interval:30s}")
    public void scanGateways() {
        offlineScanner.scan(clock.millis(), properties.getGatewayOfflineTimeout().toMillis());
    }
}
