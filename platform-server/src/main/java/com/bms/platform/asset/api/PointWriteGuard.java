package com.bms.platform.asset.api;

/**
 * 写点白名单校验（domain-model 第 13 节不变量 3）。
 *
 * <p>控制模块（M06）在创建任何控制指令前必须调用本接口；
 * {@code writable = false} 的点位一律拒绝，包括系统管理员。
 */
public interface PointWriteGuard {

    /**
     * 校验点位可写；不可写或点位不存在时抛出 4xx 业务异常。
     *
     * @param projectId 项目 ID
     * @param pointId   点位 ID
     */
    void requireWritable(long projectId, long pointId);
}
