package com.bms.platform.iam.api;

import java.util.List;

/**
 * 项目成员反查（M07 告警站内通知）：拥有该项目数据权限的启用用户。
 */
public interface ProjectMemberLookup {

    List<Long> userIds(long projectId);
}
