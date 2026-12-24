package com.bms.gateway.model;

/**
 * 点位质量码（domain-model 7.3）：16 位位掩码，0 表示正常。
 *
 * <p>网关只设置 COMM_FAIL、DEVICE_FAULT、OVERRIDDEN、CONFIG_ERROR、BACKFILL。
 */
public final class Quality {

    public static final int GOOD = 0x0000;

    public static final int STALE = 0x0001;

    public static final int COMM_FAIL = 0x0002;

    public static final int OUT_OF_RANGE = 0x0004;

    public static final int BACKFILL = 0x0008;

    public static final int ESTIMATED = 0x0010;

    public static final int MANUAL = 0x0020;

    public static final int DEVICE_FAULT = 0x0040;

    public static final int OVERRIDDEN = 0x0080;

    public static final int CONFIG_ERROR = 0x0100;

    private Quality() {
    }
}
