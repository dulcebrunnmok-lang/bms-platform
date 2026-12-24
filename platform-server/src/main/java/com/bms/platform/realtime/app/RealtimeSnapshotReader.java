package com.bms.platform.realtime.app;

import com.bms.platform.realtime.domain.Snapshot;
import java.util.Collection;
import java.util.Map;

/**
 * 实时快照读取（domain-model 第 11 节）：键 {@code rt:pt:{pointId}}，由 M04 写入。
 *
 * <p>Redis 中的数据可以完全丢失，读取不到时只是“没有实时值”，不影响历史查询。
 */
public interface RealtimeSnapshotReader {

    /** 批量读取；不存在的点位不出现在结果中。 */
    Map<Long, Snapshot> read(Collection<Long> pointIds);
}
