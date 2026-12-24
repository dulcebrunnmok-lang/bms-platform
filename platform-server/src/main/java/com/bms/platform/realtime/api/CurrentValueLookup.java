package com.bms.platform.realtime.api;

import java.util.Collection;
import java.util.Map;

/**
 * 当前值读取（Redis 快照 {@code rt:pt:{pointId}}，domain-model 第 11 节）。
 *
 * <p>供控制校验（当前值展示、互锁表达式）使用；读取不到的点位不出现在结果中。
 */
public interface CurrentValueLookup {

    /** 批量读取当前值。 */
    Map<Long, CurrentValue> read(Collection<Long> pointIds);
}
