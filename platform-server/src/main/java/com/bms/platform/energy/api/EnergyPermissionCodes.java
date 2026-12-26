package com.bms.platform.energy.api;

/**
 * 能耗模块权限码（api-design.md 第 2 节），字典见 V202612242400__energy_model.sql。
 */
public final class EnergyPermissionCodes {

    public static final String METER_READ = "nrg:meter:read";

    public static final String METER_WRITE = "nrg:meter:write";

    public static final String CATEGORY_READ = "nrg:category:read";

    public static final String CATEGORY_WRITE = "nrg:category:write";

    public static final String TENANT_READ = "nrg:tenant:read";

    public static final String TENANT_WRITE = "nrg:tenant:write";

    public static final String ALLOCATION_READ = "nrg:allocation:read";

    public static final String ALLOCATION_WRITE = "nrg:allocation:write";

    public static final String CARBON_READ = "nrg:carbon:read";

    public static final String CARBON_WRITE = "nrg:carbon:write";

    public static final String SETTLEMENT_READ = "nrg:settlement:read";

    public static final String SETTLEMENT_ADJUST = "nrg:settlement:adjust";

    public static final String SUMMARY_READ = "nrg:summary:read";

    public static final String SUMMARY_RECALC = "nrg:summary:recalc";

    public static final String TARIFF_READ = "nrg:tariff:read";

    public static final String TARIFF_WRITE = "nrg:tariff:write";

    private EnergyPermissionCodes() {
    }
}
