package com.bms.platform.iam.infra.security;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.OctetSequenceKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Access Token 签发（api-design.md 第 2 节：JWT，30 分钟有效）。
 */
class JwtTokenServiceTest {

    private final SecretKey key = new SecretKeySpec("unit-test-secret-key-0123456789012345".getBytes(UTF_8),
            "HmacSHA256");

    @Test
    void issue_shouldCarrySubjectPermissionsAndExpiry() {
        OctetSequenceKey jwk = new OctetSequenceKey.Builder(key).algorithm(JWSAlgorithm.HS256).build();
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)));
        JwtTokenService service = new JwtTokenService(encoder, "bms-platform", Duration.ofMinutes(30));

        String token = service.issue(42L, "alice", List.of("iam:user:read"));

        Jwt jwt = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build().decode(token);
        assertThat(jwt.getSubject()).isEqualTo("42");
        assertThat(jwt.getClaimAsString("username")).isEqualTo("alice");
        assertThat(jwt.getClaimAsStringList("perm")).containsExactly("iam:user:read");
        assertThat(jwt.getExpiresAt()).isAfter(Instant.now());
        assertThat(service.expiresInSeconds()).isEqualTo(1800);
    }
}
