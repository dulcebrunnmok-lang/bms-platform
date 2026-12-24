package com.bms.platform.shared.web;

import java.util.List;
import java.util.Map;

/**
 * 幂等键缓存下来的响应，用于重放（api-design.md 1.1）。
 *
 * @param status      原响应状态码
 * @param contentType 原响应 Content-Type
 * @param headers     需要一并重放的响应头（不含 Content-Length、Date 等由容器生成的头部）
 * @param body        原响应体
 */
public record StoredResponse(int status, String contentType, Map<String, List<String>> headers, byte[] body) {

    public StoredResponse {
        headers = headers == null ? Map.of() : Map.copyOf(headers);
        body = body == null ? new byte[0] : body.clone();
    }

    @Override
    public byte[] body() {
        return body.clone();
    }
}
