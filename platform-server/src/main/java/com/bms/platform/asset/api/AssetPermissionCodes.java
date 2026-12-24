package com.bms.platform.asset.api;

/**
 * 资产模块权限码（api-design.md 第 2 节：`{模块}:{资源}:{动作}`）。
 *
 * <p>权限码字典存于 {@code iam_permission} 表，新增权限码必须同时提供 Flyway 迁移脚本
 * （见 V202612241400__asset_init.sql）。
 */
public final class AssetPermissionCodes {

    /** 查看空间。 */
    public static final String SPACE_READ = "ast:space:read";

    /** 维护空间（创建、修改、移动、删除）。 */
    public static final String SPACE_WRITE = "ast:space:write";

    /** 查看设备。 */
    public static final String EQUIPMENT_READ = "ast:equipment:read";

    /** 维护设备。 */
    public static final String EQUIPMENT_WRITE = "ast:equipment:write";

    /** 查看语义关系。 */
    public static final String RELATION_READ = "ast:relation:read";

    /** 维护语义关系。 */
    public static final String RELATION_WRITE = "ast:relation:write";

    /** 查看点位与字典（/points、/tag-defs、/units）。 */
    public static final String POINT_READ = "ast:point:read";

    /** 维护点位与标签。 */
    public static final String POINT_WRITE = "ast:point:write";

    /** 查看采集网关与设备发现结果。 */
    public static final String GATEWAY_READ = "ast:gateway:read";

    /** 维护采集网关、发起并采纳设备发现。 */
    public static final String GATEWAY_WRITE = "ast:gateway:write";

    /** 查看通道。 */
    public static final String CHANNEL_READ = "ast:channel:read";

    /** 维护通道。 */
    public static final String CHANNEL_WRITE = "ast:channel:write";

    /** 查看通信设备。 */
    public static final String DEVICE_READ = "ast:device:read";

    /** 维护通信设备。 */
    public static final String DEVICE_WRITE = "ast:device:write";

    private AssetPermissionCodes() {
    }
}
