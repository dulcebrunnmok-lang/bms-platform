package com.bms.platform.iam.api;

import java.util.Optional;

/**
 * 项目信息查询（由 M02 资产模块实现）。
 *
 * <p>IAM 不反向依赖 M02：接口定义在 IAM 的 api 包，由 M02 实现；没有实现时 IAM 只回显项目 ID。
 */
public interface ProjectInfoProvider {

    Optional<ProjectInfo> find(long projectId);
}
