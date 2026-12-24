package com.bms.platform.energy.infra.entity;

import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 租户与空间的对应关系（复合主键，不使用 BaseMapper 的 ID 操作）。
 */
@TableName("tenant_space")
public class TenantSpaceEntity {

    public Long tenantId;

    public Long spaceId;

    public Long projectId;
}
