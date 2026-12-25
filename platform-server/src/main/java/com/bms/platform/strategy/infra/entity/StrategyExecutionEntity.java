package com.bms.platform.strategy.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.shared.mybatis.JsonbTypeHandler;
import java.time.OffsetDateTime;

/**
 * 场景 / 日程执行记录（M09）。
 */
@TableName(value = "strategy_execution", autoResultMap = true)
public class StrategyExecutionEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    /** SCENE / SCHEDULE。 */
    public String triggerType;

    public Long sceneId;

    public Long scheduleId;

    /** RUNNING / SUCCEEDED / PARTIAL / FAILED。 */
    public String status;

    public Integer totalActions;

    public Integer succeeded;

    public Integer failed;

    public String message;

    @TableField(typeHandler = JsonbTypeHandler.class)
    public Object detail;

    public OffsetDateTime startedAt;

    public OffsetDateTime finishedAt;

    public Long createdBy;
}
