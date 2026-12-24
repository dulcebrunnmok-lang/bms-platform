package com.bms.platform.asset.infra.security;

import com.bms.platform.asset.app.GatewayIdentityResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 从 Servlet 容器提供的客户端证书解析网关身份（mTLS）。
 *
 * <p>Tomcat 在启用客户端认证后把证书链写入标准属性
 * {@value #X509_ATTRIBUTE}；该属性由容器填充，客户端无法伪造，
 * 因此不读取任何可被伪造的请求头。
 */
@Component
public class ClientCertificateGatewayIdentity implements GatewayIdentityResolver {

    /** Servlet 规范定义的客户端证书属性名。 */
    public static final String X509_ATTRIBUTE = "jakarta.servlet.request.X509Certificate";

    @Override
    public Optional<String> clientCertificateFingerprint() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return Optional.empty();
        }
        HttpServletRequest request = attributes.getRequest();
        Object value = request.getAttribute(X509_ATTRIBUTE);
        if (!(value instanceof X509Certificate[] chain) || chain.length == 0) {
            return Optional.empty();
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded());
            return Optional.of(HexFormat.of().formatHex(digest));
        } catch (CertificateEncodingException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("无法计算客户端证书指纹", ex);
        }
    }

    /** 证书指纹的统一格式：SHA-256 小写十六进制。 */
    public static String fingerprintOf(byte[] encodedCertificate) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(encodedCertificate);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("无法计算客户端证书指纹", ex);
        }
    }
}
