package com.bms.platform.asset.api;

import java.util.Map;

/**
 * 控制所需的点位信息（M06 校验流水线，control-safety.md 第 4 节）。
 *
 * <p>包含点位可写属性、写策略、所属网关与项目编码；网关在线状态不在此处，
 * 因为它来自 M04 写入的 Redis 运行时状态。
 *
 * @param id                        点位 ID
 * @param projectId                 项目 ID
 * @param projectCode               项目编码（MQTT 主题 {@code {p}}）
 * @param equipId                   所属设备；为空表示未挂在设备上
 * @param spaceId                   数据权限归属空间（点位自身或所属设备的空间）
 * @param writable                  是否可写
 * @param enabled                   是否启用
 * @param valueType                 {@code ANALOG / DIGITAL / ENUM / ACCUM}
 * @param unit                      工程单位，可为空
 * @param gatewayId                 所属采集网关；为空表示没有物理网关
 * @param gatewayCode               网关编码（MQTT 主题 {@code {gw}}）
 * @param gatewayEnabled            网关是否启用
 * @param gatewayConfigVersion      网关当前配置版本
 * @param gatewayAppliedConfigVersion 网关已生效的配置版本
 * @param writePolicy               写点策略（JSONB），结构见 contracts/schemas/point.write_policy.schema.json
 */
public record ControlPointRef(
        long id,
        long projectId,
        String projectCode,
        Long equipId,
        Long spaceId,
        boolean writable,
        boolean enabled,
        String valueType,
        String unit,
        Long gatewayId,
        String gatewayCode,
        boolean gatewayEnabled,
        long gatewayConfigVersion,
        long gatewayAppliedConfigVersion,
        Map<String, Object> writePolicy) {
}
