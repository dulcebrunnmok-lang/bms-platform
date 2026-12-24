package com.bms.platform.asset.app;

import java.util.Optional;

/**
 * 网关身份解析（gateway.yaml：网关身份由双向 TLS 客户端证书确定，不接受参数指定网关）。
 *
 * <p>实现位于 {@code infra} 包，读取 Servlet 容器写入的客户端证书；无证书时返回空。
 */
public interface GatewayIdentityResolver {

    /** 当前请求的客户端证书 SHA-256 指纹（小写十六进制）；没有证书时返回空。 */
    Optional<String> clientCertificateFingerprint();
}
