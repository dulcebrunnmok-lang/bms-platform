package com.bms.platform.iam.infra.security;

import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * 把 JWT 的 {@code perm} 声明转换为权限码 authorities，
 * 供 {@code @PreAuthorize("hasAuthority('{模块}:{资源}:{动作}')")} 使用。
 *
 * <p>写成具体类（而不是 lambda）是为了保留泛型信息：Spring MVC 的 ConversionService
 * 会把容器中的 {@link Converter} Bean 一并注册，无法解析泛型的匿名实现会导致上下文启动失败。
 */
public class JwtPermissionsConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<String> permissions = jwt.getClaimAsStringList("perm");
        List<SimpleGrantedAuthority> authorities = permissions == null
                ? List.of()
                : permissions.stream().map(SimpleGrantedAuthority::new).toList();
        return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
    }
}
