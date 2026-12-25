package com.bms.platform.energy.api;

import com.bms.platform.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 能耗模块错误码（api-design.md 1.2，模块缩写 NRG）。
 */
public enum EnergyErrorCode implements ErrorCode {

    METER_NOT_FOUND("NRG-001", HttpStatus.NOT_FOUND, "计量表不存在"),
    METER_CODE_EXISTS("NRG-002", HttpStatus.CONFLICT, "计量表编码已存在"),
    METER_INVALID("NRG-003", HttpStatus.UNPROCESSABLE_ENTITY, "计量表配置不合法"),
    RATIO_INVALID("NRG-004", HttpStatus.UNPROCESSABLE_ENTITY, "倍率记录不合法"),
    ALLOCATION_INVALID("NRG-005", HttpStatus.UNPROCESSABLE_ENTITY, "分摊规则不合法"),
    CATEGORY_EXISTS("NRG-006", HttpStatus.CONFLICT, "分项编码已存在"),
    TENANT_INVALID("NRG-007", HttpStatus.UNPROCESSABLE_ENTITY, "租户信息不合法"),
    CARBON_INVALID("NRG-008", HttpStatus.UNPROCESSABLE_ENTITY, "碳排放因子不合法"),
    SETTLEMENT_NOT_FOUND("NRG-009", HttpStatus.NOT_FOUND, "日结算不存在"),
    SETTLEMENT_ADJUSTED("NRG-010", HttpStatus.UNPROCESSABLE_ENTITY, "该日结算已人工修正"),
    SETTLEMENT_INVALID("NRG-011", HttpStatus.UNPROCESSABLE_ENTITY, "日结算修正不合法");

    private final String code;
    private final HttpStatus status;
    private final String title;

    EnergyErrorCode(String code, HttpStatus status, String title) {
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
