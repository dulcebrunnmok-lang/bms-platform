package com.bms.ingest.domain;

/**
 * 主题中的网关标识解析结果（由 project 编码 + gateway 编码确定，避免网关伪造其他项目的数据）。
 */
public record GatewayRef(long id, long projectId, String projectCode, String gatewayCode) {
}
