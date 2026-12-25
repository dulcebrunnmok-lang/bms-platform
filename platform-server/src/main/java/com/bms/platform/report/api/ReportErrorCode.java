package com.bms.platform.report.api;

import com.bms.platform.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** 报表错误码（模块缩写 RPT）。 */
public enum ReportErrorCode implements ErrorCode {

    TEMPLATE_NOT_FOUND("RPT-001", HttpStatus.NOT_FOUND, "报表模板不存在"),
    TEMPLATE_INVALID("RPT-002", HttpStatus.UNPROCESSABLE_ENTITY, "报表模板配置不合法"),
    REPORT_NOT_FOUND("RPT-003", HttpStatus.NOT_FOUND, "报表不存在"),
    REPORT_NOT_READY("RPT-004", HttpStatus.UNPROCESSABLE_ENTITY, "报表尚未生成完成"),
    REPORT_INVALID("RPT-005", HttpStatus.UNPROCESSABLE_ENTITY, "报表生成参数不合法"),
    EXPORT_FORMAT_INVALID("RPT-006", HttpStatus.UNPROCESSABLE_ENTITY, "只支持 XLSX 或 PDF 导出");

    private final String code;

    private final HttpStatus status;

    private final String title;

    ReportErrorCode(String code, HttpStatus status, String title) {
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
