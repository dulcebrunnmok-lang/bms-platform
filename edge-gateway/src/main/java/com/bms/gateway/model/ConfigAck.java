package com.bms.gateway.model;

import java.util.List;

/**
 * 配置生效回执（mqtt-protocol 6：{@code config/ack}）。
 *
 * @param version 配置版本
 * @param result  APPLIED / PARTIAL / REJECTED
 * @param errors  部分点位或整体失败的原因
 */
public record ConfigAck(long version, String result, List<Error> errors) {

    public static final String APPLIED = "APPLIED";

    public static final String PARTIAL = "PARTIAL";

    public static final String REJECTED = "REJECTED";

    public record Error(Long pointId, String code, String msg) {
    }
}
