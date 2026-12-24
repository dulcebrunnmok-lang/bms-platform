package com.bms.gateway.model;

/**
 * 指令回执（mqtt-protocol.md 7.2）：RECEIVED / WRITTEN / CONFIRMED / FAILED。
 *
 * @param cmdId    指令 ID
 * @param stage    阶段
 * @param readback 回读值（CONFIRMED 时给出）
 * @param code     失败代码；成功为 {@code OK}
 * @param msg      失败说明
 */
public record CmdAck(long cmdId, String stage, Double readback, String code, String msg) {

    public static final String RECEIVED = "RECEIVED";

    public static final String WRITTEN = "WRITTEN";

    public static final String CONFIRMED = "CONFIRMED";

    public static final String FAILED = "FAILED";

    public static final String OK = "OK";

    public static CmdAck received(long cmdId) {
        return new CmdAck(cmdId, RECEIVED, null, OK, null);
    }

    public static CmdAck written(long cmdId) {
        return new CmdAck(cmdId, WRITTEN, null, OK, null);
    }

    public static CmdAck confirmed(long cmdId, Double readback) {
        return new CmdAck(cmdId, CONFIRMED, readback, OK, null);
    }

    public static CmdAck failed(long cmdId, String code, String msg) {
        return new CmdAck(cmdId, FAILED, null, code, msg);
    }

    public boolean terminal() {
        return CONFIRMED.equals(stage) || FAILED.equals(stage);
    }
}
