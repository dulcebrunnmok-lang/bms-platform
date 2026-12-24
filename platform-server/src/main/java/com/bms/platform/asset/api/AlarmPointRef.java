package com.bms.platform.asset.api;

/**
 * 告警引擎所需的点位属性（M07）：选择器匹配、网关归属与数据权限过滤。
 *
 * @param id         点位 ID
 * @param projectId  项目 ID
 * @param equipId    所属设备
 * @param spaceId    数据权限归属空间（点位自身或所属设备）
 * @param gatewayId  所属采集网关；无物理网关时为空
 * @param code       点位编码
 * @param name       点位名称
 * @param semanticKey 语义键
 * @param valueType  值类型
 * @param markers    标记标签
 */
public record AlarmPointRef(
        long id,
        long projectId,
        Long equipId,
        Long spaceId,
        Long gatewayId,
        String code,
        String name,
        String semanticKey,
        String valueType,
        java.util.List<String> markers) {
}
