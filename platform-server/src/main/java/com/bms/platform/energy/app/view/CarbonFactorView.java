package com.bms.platform.energy.app.view;

import java.math.BigDecimal;

/**
 * 碳排放因子视图。
 */
public record CarbonFactorView(long id, Long projectId, String energyType, String gridRegion, int year,
        BigDecimal factor, String unit, String source) {
}
