package com.bms.platform.iam.app;

import java.util.List;

/**
 * 创建/修改用户的命令。
 *
 * @param username    用户名（全局唯一，不区分大小写）
 * @param password    明文密码；修改时为空表示不改密码
 * @param version     乐观锁版本；创建时为 null
 * @param roleIds     角色 ID，必须属于当前项目
 */
public record UserCommand(String username, String displayName, String email, String phone, String password,
        Boolean enabled, List<Long> roleIds, Integer version) {
}
