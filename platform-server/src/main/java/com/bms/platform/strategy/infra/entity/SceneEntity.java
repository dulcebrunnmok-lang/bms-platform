package com.bms.platform.strategy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import java.time.OffsetDateTime;

/**
 * 场景：一组按顺序执行的控制动作（M09）。
 */
@TableName(value = "scene", autoResultMap = true)
public class SceneEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String name;

    /** 创建人失去项目权限后自动停用（control-safety 8.1）。 */
    public Boolean enabled;

    public Integer intervalS;

    public String failureStrategy;

    @TableField(typeHandler = JsonbTypeHandler.class)
    public Object actions;

    public Long createdBy;

    public Long updatedBy;

    public OffsetDateTime createdAt;

    public OffsetDateTime updatedAt;

    public Integer version;

    public Boolean deleted;
}
