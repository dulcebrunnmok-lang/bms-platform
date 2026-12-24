package com.bms.platform.iam.web;

import com.bms.platform.iam.api.DataScope;
import com.bms.platform.iam.api.ProjectInfo;
import com.bms.platform.iam.app.view.AuditLogView;
import com.bms.platform.iam.app.view.CurrentUserView;
import com.bms.platform.iam.app.view.RoleView;
import com.bms.platform.iam.app.view.UserView;
import com.bms.platform.iam.web.dto.AuditLogResponse;
import com.bms.platform.iam.web.dto.CurrentUserResponse;
import com.bms.platform.iam.web.dto.DataScopeResponse;
import com.bms.platform.iam.web.dto.RoleResponse;
import com.bms.platform.iam.web.dto.UserResponse;
import org.mapstruct.Mapper;

/**
 * 视图 → 响应 DTO 的转换（dev-conventions 3.1：对象转换使用 MapStruct）。
 *
 * <p>ID 由 long 转换为字符串（api-design.md 1：雪花 ID 超出 JS 数字精度）。
 */
@Mapper(componentModel = "spring")
public interface IamWebMapper {

    UserResponse toResponse(UserView view);

    DataScopeResponse toResponse(DataScope scope);

    RoleResponse toResponse(RoleView view);

    CurrentUserResponse.ProjectResponse toResponse(ProjectInfo info);

    CurrentUserResponse toResponse(CurrentUserView view);

    AuditLogResponse toResponse(AuditLogView view);
}
