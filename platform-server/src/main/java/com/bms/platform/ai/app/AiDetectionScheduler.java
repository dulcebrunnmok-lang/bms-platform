package com.bms.platform.ai.app;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 每小时执行一次能耗异常检测（M13）。AI 服务停止时 {@link AiAnomalyService#detect} 自行降级。 */
@Component
public class AiDetectionScheduler {

    private final AiAnomalyService anomalyService;

    public AiDetectionScheduler(AiAnomalyService anomalyService) {
        this.anomalyService = anomalyService;
    }

    @Scheduled(cron = "0 10 * * * *")
    public void detectHourly() {
        anomalyService.detectAllProjects();
    }
}
