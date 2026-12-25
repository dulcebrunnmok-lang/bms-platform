package com.bms.platform.graphic.api;

import com.bms.platform.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 组态模块错误码（api-design.md 1.2，模块缩写 GFX）。
 */
public enum GraphicErrorCode implements ErrorCode {

    GRAPHIC_NOT_FOUND("GFX-001", HttpStatus.NOT_FOUND, "组态画面不存在"),
    GRAPHIC_INVALID("GFX-002", HttpStatus.UNPROCESSABLE_ENTITY, "组态画面配置不合法"),
    CONTENT_INVALID("GFX-003", HttpStatus.UNPROCESSABLE_ENTITY, "画面内容不合法"),
    RUNTIME_UNRESOLVED("GFX-004", HttpStatus.UNPROCESSABLE_ENTITY, "画面点位绑定无法解析"),
    SYMBOL_NOT_FOUND("GFX-005", HttpStatus.NOT_FOUND, "图元不存在"),
    SYMBOL_CODE_EXISTS("GFX-006", HttpStatus.CONFLICT, "图元编码已存在"),
    SYMBOL_INVALID("GFX-007", HttpStatus.UNPROCESSABLE_ENTITY, "图元配置不合法"),
    FILE_INVALID("GFX-008", HttpStatus.UNPROCESSABLE_ENTITY, "上传文件不合法"),
    FILE_NOT_FOUND("GFX-009", HttpStatus.NOT_FOUND, "文件不存在");

    private final String code;
    private final HttpStatus status;
    private final String title;

    GraphicErrorCode(String code, HttpStatus status, String title) {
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
