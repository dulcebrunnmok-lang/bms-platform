package com.bms.platform.asset.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 单位字典（domain-model 7.4，全局）：code 为主键。
 */
@TableName("unit_def")
public class UnitDefEntity {

    @TableId(type = IdType.INPUT)
    private String code;

    private String symbol;

    private String quantity;

    private Double siFactor;

    private Double siOffset;

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getSymbol() {
        return symbol;
    }

    public void setSymbol(String symbol) {
        this.symbol = symbol;
    }

    public String getQuantity() {
        return quantity;
    }

    public void setQuantity(String quantity) {
        this.quantity = quantity;
    }

    public Double getSiFactor() {
        return siFactor;
    }

    public void setSiFactor(Double siFactor) {
        this.siFactor = siFactor;
    }

    public Double getSiOffset() {
        return siOffset;
    }

    public void setSiOffset(Double siOffset) {
        this.siOffset = siOffset;
    }
}
