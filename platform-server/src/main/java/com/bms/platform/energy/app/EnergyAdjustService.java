package com.bms.platform.energy.app;

import com.bms.platform.energy.app.view.EnergyQueryView;
import com.bms.platform.energy.infra.entity.EnergySettlementEntity;
import java.math.BigDecimal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人工修正日结算并刷新对应日期的维度汇总（energy-calculation.md 第 11 节）。
 */
@Service
public class EnergyAdjustService {

    private final EnergySettlementService settlementService;

    private final EnergySummaryService summaryService;

    public EnergyAdjustService(EnergySettlementService settlementService,
            EnergySummaryService summaryService) {
        this.settlementService = settlementService;
        this.summaryService = summaryService;
    }

    @Transactional
    public EnergyQueryView.Settlement adjust(long projectId, long settlementId, BigDecimal usage,
            String reason, long userId) {
        EnergySettlementEntity entity = settlementService.adjustById(projectId, settlementId, usage,
                reason, userId);
        // 修正会触发对应维度汇总的重算。
        summaryService.recalculate(projectId, entity.statDate);
        return EnergySettlementService.toView(entity);
    }
}
