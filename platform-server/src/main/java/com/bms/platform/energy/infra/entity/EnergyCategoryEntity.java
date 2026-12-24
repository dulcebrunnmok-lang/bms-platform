package com.bms.platform.energy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 能耗分项（domain-model 8.4）：project_id 为空表示内置导则分项。
 */
@TableName("energy_category")
public class EnergyCategoryEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String code;

    public String parentCode;

    public String name;

    public String energyType;

    public Integer sortNo;
}
