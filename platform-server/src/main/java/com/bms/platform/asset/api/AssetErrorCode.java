package com.bms.platform.asset.api;

import com.bms.platform.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 资产模块错误码（api-design.md 1.2：`{模块缩写}-{三位数字}`，资产缩写为 AST）。
 */
public enum AssetErrorCode implements ErrorCode {

    SPACE_NOT_FOUND("AST-001", HttpStatus.NOT_FOUND, "空间不存在"),
    SPACE_CODE_EXISTS("AST-002", HttpStatus.CONFLICT, "空间编码已存在"),
    SPACE_HAS_CHILDREN("AST-003", HttpStatus.UNPROCESSABLE_ENTITY, "空间下仍有子空间，不能删除"),
    SPACE_HAS_EQUIPMENTS("AST-004", HttpStatus.UNPROCESSABLE_ENTITY, "空间下仍有设备，不能删除"),
    SPACE_DEPTH_EXCEEDED("AST-005", HttpStatus.UNPROCESSABLE_ENTITY, "空间层级超过上限"),
    SPACE_MOVE_INTO_SUBTREE("AST-006", HttpStatus.UNPROCESSABLE_ENTITY, "不能把空间移动到自己或自己的子树下"),
    SPACE_TYPE_NOT_ALLOWED("AST-007", HttpStatus.UNPROCESSABLE_ENTITY, "空间类型与层级不匹配"),
    EQUIPMENT_NOT_FOUND("AST-008", HttpStatus.NOT_FOUND, "设备不存在"),
    EQUIPMENT_CODE_EXISTS("AST-009", HttpStatus.CONFLICT, "设备编码已存在"),
    EQUIPMENT_PARENT_CYCLE("AST-010", HttpStatus.UNPROCESSABLE_ENTITY, "设备组成关系不能形成环"),
    EQUIPMENT_HAS_CHILDREN("AST-011", HttpStatus.UNPROCESSABLE_ENTITY, "设备下仍有组成设备，不能删除"),
    RELATION_NOT_FOUND("AST-012", HttpStatus.NOT_FOUND, "语义关系不存在"),
    RELATION_EXISTS("AST-013", HttpStatus.CONFLICT, "语义关系已存在"),
    RELATION_INVALID("AST-014", HttpStatus.UNPROCESSABLE_ENTITY, "语义关系引用的实体不合法"),
    VERSION_CONFLICT("AST-015", HttpStatus.CONFLICT, "数据已被他人修改，请刷新后重试");

    private final String code;
    private final HttpStatus status;
    private final String title;

    AssetErrorCode(String code, HttpStatus status, String title) {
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
