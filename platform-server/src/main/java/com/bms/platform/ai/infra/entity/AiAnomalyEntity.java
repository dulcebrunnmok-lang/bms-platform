package com.bms.platform.ai.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** AI 能耗异常（M13）：同一项目+表+时刻唯一，保存用户反馈。 */
@TableName("ai_anomaly")
public class AiAnomalyEntity {

    @TableId(type = IdType.INPUT)
    public Long id;

    public Long projectId;

    public String meterId;

    public OffsetDateTime at;

    public BigDecimal expectedUsage;

    public BigDecimal actualUsage;

    public BigDecimal score;

    public String reason;

    public String feedback;

    public Long feedbackBy;

    public String feedbackNote;

    public OffsetDateTime feedbackAt;

    public OffsetDateTime createdAt;
}
