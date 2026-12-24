package com.bms.platform.iam.infra.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;

/**
 * 签发 Access Token（api-design.md 第 2 节：JWT，有效期 30 分钟）。
 *
 * <p>权限码放在 {@code perm} 声明中，资源服务器据此生成 authorities；
 * 权限变更最迟在 Token 过期后生效。
 */
public class JwtTokenService {

    private final JwtEncoder encoder;

    private final String issuer;

    private final Duration accessTokenTtl;

    public JwtTokenService(JwtEncoder encoder, String issuer, Duration accessTokenTtl) {
        this.encoder = encoder;
        this.issuer = issuer;
        this.accessTokenTtl = accessTokenTtl;
    }

    /** Access Token 有效期（秒），用于响应体的 {@code expiresIn}。 */
    public long expiresInSeconds() {
        return accessTokenTtl.toSeconds();
    }

    /**
     * 签发 Access Token。
     *
     * @param userId      用户 ID
     * @param username    用户名（便于日志定位，不用于鉴权）
     * @param permissions 权限码
     */
    public String issue(long userId, String username, Collection<String> permissions) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(Long.toString(userId))
                .issuedAt(now)
                .expiresAt(now.plus(accessTokenTtl))
                .claim("username", username)
                .claim("perm", List.copyOf(permissions))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
