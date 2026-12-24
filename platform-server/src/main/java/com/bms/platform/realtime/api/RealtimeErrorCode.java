package com.bms.platform.realtime.api;

import com.bms.platform.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 实时与历史查询错误码（api-design.md 1.2：`{模块缩写}-{三位数字}`，实时缩写为 RT）。
 */
public enum RealtimeErrorCode implements ErrorCode {

    INVALID_TIME_RANGE("RT-001", HttpStatus.UNPROCESSABLE_ENTITY, "开始时间必须早于结束时间"),
    UNSUPPORTED_RESOLUTION("RT-002", HttpStatus.UNPROCESSABLE_ENTITY, "不支持的数据精度"),
    UNSUPPORTED_AGGREGATION("RT-003", HttpStatus.UNPROCESSABLE_ENTITY, "不支持的聚合方式"),
    TOO_MANY_POINTS("RT-004", HttpStatus.UNPROCESSABLE_ENTITY, "单次查询的点位数量超出上限"),
    SUBSCRIPTION_REJECTED("RT-005", HttpStatus.TOO_MANY_REQUESTS, "实时订阅超出限额或连接已失效");

    private final String code;
    private final HttpStatus status;
    private final String title;

    RealtimeErrorCode(String code, HttpStatus status, String title) {
        this.code = code;
        this.status = status;
        this.title = title;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String title() {
        return title;
    }
}
