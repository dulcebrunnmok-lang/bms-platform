package com.bms.ingest.mqtt;

/**
 * 上行消息不合法（拒绝原因固定，便于作为指标标签）。
 *
 * <p>非法消息不重投：即使重投也无法通过校验，直接 ACK 并计入 {@code ingest_dropped_total}。
 */
public class InvalidUplinkException extends RuntimeException {

    private final String reason;

    public InvalidUplinkException(String reason, String message) {
        super(message);
        this.reason = reason;
    }

    public InvalidUplinkException(String reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }

    /** 原因：不是合法 JSON。 */
    public static final String INVALID_JSON = "INVALID_JSON";

    /** 原因：不符合 contracts/mqtt 下的 JSON Schema。 */
    public static final String SCHEMA_VIOLATION = "SCHEMA_VIOLATION";
}
