package com.bms.platform.asset.infra.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.bms.platform.asset.domain.EntityKind;
import com.bms.platform.asset.domain.RelationType;
import java.time.OffsetDateTime;

/**
 * 语义关系（domain-model 5.2）：唯一约束为 {@code (src_kind, src_id, rel_type, dst_kind, dst_id)}。
 */
@TableName("entity_relation")
public class EntityRelationEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long projectId;

    private EntityKind srcKind;

    private Long srcId;

    private RelationType relType;

    private EntityKind dstKind;

    private Long dstId;

    private OffsetDateTime createdAt;

    private Long createdBy;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getProjectId() {
        return projectId;
    }

    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    public EntityKind getSrcKind() {
        return srcKind;
    }

    public void setSrcKind(EntityKind srcKind) {
        this.srcKind = srcKind;
    }

    public Long getSrcId() {
        return srcId;
    }

    public void setSrcId(Long srcId) {
        this.srcId = srcId;
    }

    public RelationType getRelType() {
        return relType;
    }

    public void setRelType(RelationType relType) {
        this.relType = relType;
    }

    public EntityKind getDstKind() {
        return dstKind;
    }

    public void setDstKind(EntityKind dstKind) {
        this.dstKind = dstKind;
    }

    public Long getDstId() {
        return dstId;
    }

    public void setDstId(Long dstId) {
        this.dstId = dstId;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(Long createdBy) {
        this.createdBy = createdBy;
    }
}
