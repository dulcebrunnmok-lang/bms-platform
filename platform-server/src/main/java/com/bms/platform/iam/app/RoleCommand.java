package com.bms.platform.iam.app;

/**
 * 创建/修改角色的命令。
 *
 * @param version 乐观锁版本；创建时为 null
 */
public record RoleCommand(String code, String name, String description, Integer version) {
}
