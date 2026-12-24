package com.bms.platform.iam.api;

import com.bms.platform.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * IAM 模块错误码（api-design.md 1.2：`{模块缩写}-{三位数字}`）。
 */
public enum IamErrorCode implements ErrorCode {

    INVALID_CREDENTIALS("IAM-001", HttpStatus.UNAUTHORIZED, "用户名或密码错误"),
    INVALID_REFRESH_TOKEN("IAM-002", HttpStatus.UNAUTHORIZED, "登录状态已失效，请重新登录"),
    ACCOUNT_LOCKED("IAM-003", HttpStatus.UNAUTHORIZED, "账号已锁定，请稍后再试"),
    ACCOUNT_DISABLED("IAM-004", HttpStatus.FORBIDDEN, "账号已停用"),
    USERNAME_EXISTS("IAM-005", HttpStatus.CONFLICT, "用户名已存在"),
    ROLE_CODE_EXISTS("IAM-006", HttpStatus.CONFLICT, "角色编码已存在"),
    USER_NOT_FOUND("IAM-007", HttpStatus.NOT_FOUND, "用户不存在"),
    ROLE_NOT_FOUND("IAM-008", HttpStatus.NOT_FOUND, "角色不存在"),
    WEAK_PASSWORD("IAM-009", HttpStatus.UNPROCESSABLE_ENTITY, "密码不符合安全策略"),
    INVALID_DATA_SCOPE("IAM-010", HttpStatus.UNPROCESSABLE_ENTITY, "数据权限配置不合法"),
    ROLE_IN_USE("IAM-011", HttpStatus.CONFLICT, "角色仍被用户使用，不能删除"),
    PROJECT_FORBIDDEN("IAM-012", HttpStatus.FORBIDDEN, "没有该项目的访问权限"),
    UNKNOWN_PERMISSION("IAM-013", HttpStatus.UNPROCESSABLE_ENTITY, "权限码不存在"),
    VERSION_CONFLICT("IAM-014", HttpStatus.CONFLICT, "数据已被他人修改，请刷新后重试"),
    ROLE_NOT_IN_PROJECT("IAM-015", HttpStatus.UNPROCESSABLE_ENTITY, "角色不属于当前项目");

    private final String code;
    private final HttpStatus status;
    private final String title;

    IamErrorCode(String code, HttpStatus status, String title) {
        this.code = code;
        this.status = status;
        this.title = title;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String title() {
        return title;
    }
}
