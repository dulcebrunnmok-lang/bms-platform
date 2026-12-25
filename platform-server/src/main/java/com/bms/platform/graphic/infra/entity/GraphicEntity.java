package com.bms.platform.graphic.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 组态画面（domain-model 9.4：{@code graphic}）。
 */
@TableName(value = "graphic", autoResultMap = true)
public class GraphicEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String name;

    /** EQUIP_TEMPLATE / CUSTOM / FLOOR_PLAN。 */
    public String kind;

    public String equipType;

    @TableField(typeHandler = JsonbTypeHandler.class)
    public Map<String, Object> draftContent;

    /** 运行态只读取这个字段。 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    public Map<String, Object> publishedContent;

    public Integer publishedVersion;

    public OffsetDateTime createdAt;

    public OffsetDateTime updatedAt;

    public Long createdBy;

    public Long updatedBy;

    public Integer version;

    public Boolean deleted;
}
