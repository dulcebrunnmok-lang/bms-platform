package com.bms.platform.energy.app.view;

import java.math.BigDecimal;
import java.util.List;

/**
 * 租户视图。
 */
public record TenantView(long id, String code, String name, String contact, BigDecimal areaM2,
        List<Long> spaceIds) {
}
