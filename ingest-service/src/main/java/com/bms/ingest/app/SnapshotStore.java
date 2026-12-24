package com.bms.ingest.app;

import com.bms.ingest.domain.Snapshot;
import java.util.List;
import java.util.Map;

/**
 * 实时快照存储（domain-model 第 11 节）：键 {@code rt:pt:{pointId}}，不设过期时间。
 *
 * <p>快照可以丢失：重启后由下一轮上报自动恢复，不影响历史数据的正确性。
 */
public interface SnapshotStore {

    /** 批量读取（MGET，每批不超过 2000 个键）。返回的 Map 只包含存在的键。 */
    Map<Long, Snapshot> read(List<Long> pointIds);

    void write(List<Snapshot> snapshots);

    /** 扫描全部快照，供 STALE 定时任务使用；单次最多返回 {@code limit} 条。 */
    List<Snapshot> scan(int limit);
}
