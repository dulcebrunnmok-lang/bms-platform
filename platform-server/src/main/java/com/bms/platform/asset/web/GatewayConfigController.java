package com.bms.platform.asset.web;

import com.bms.platform.asset.api.AssetErrorCode;
import com.bms.platform.asset.app.GatewayConfigService;
import com.bms.platform.asset.app.GatewayIdentityResolver;
import com.bms.platform.asset.web.dto.GatewayConfigResponse;
import com.bms.platform.shared.error.BizException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 网关配置接口（contracts/openapi/gateway.yaml）：双向 TLS，网关身份由客户端证书确定。
 *
 * <p>该接口不经过 JWT 认证（{@code /gw-api/**} 在安全配置中放行），身份校验由
 * {@link GatewayIdentityResolver} + 网关证书指纹完成：没有证书或证书未注册都返回 401。
 */
@RestController
@RequestMapping("/gw-api/v1")
public class GatewayConfigController {

    private final GatewayConfigService gatewayConfigService;

    private final GatewayIdentityResolver identityResolver;

    private final AssetWebMapper mapper;

    public GatewayConfigController(GatewayConfigService gatewayConfigService,
            GatewayIdentityResolver identityResolver, AssetWebMapper mapper) {
        this.gatewayConfigService = gatewayConfigService;
        this.identityResolver = identityResolver;
        this.mapper = mapper;
    }

    @GetMapping("/config")
    public GatewayConfigResponse config(@RequestParam long version) {
        String fingerprint = identityResolver.clientCertificateFingerprint()
                .orElseThrow(() -> new BizException(AssetErrorCode.CERTIFICATE_UNAUTHORIZED,
                        "缺少客户端证书，无法识别网关"));
        return mapper.toResponse(gatewayConfigService.loadForGateway(fingerprint, version));
    }
}
