package com.bms.platform.asset.api;

import java.time.ZoneId;
import java.util.List;

/**
 * 项目目录查询（M08 能耗计算使用）。
 *
 * <p>“日”必须按项目时区划分（domain-model.md 修订 A2），M02 是项目元数据的唯一来源；
 * 定时任务还需要遍历所有运行中的项目。
 */
public interface ProjectLookup {

    /** 项目时区；项目不存在或配置非法时返回 {@code Asia/Shanghai}。 */
    ZoneId timezone(long projectId);

    /** 运行中的项目 ID（供定时计算任务遍历）。 */
    List<Long> activeProjectIds();
}
