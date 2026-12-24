package com.bms.platform.energy.app.view;

/**
 * 能耗分项视图。
 */
public record CategoryView(long id, Long projectId, String code, String parentCode, String name,
        String energyType, int sortNo) {
}
