package com.bms.gateway.backfill;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BackfillStoreTest {

    @Test
    void appendsReadsAndDeletes(@TempDir Path directory) {
        try (BackfillStore store = new BackfillStore(directory)) {
            long first = store.append("{\"a\":1}", 3, 1000);
            store.append("{\"a\":2}", 2, 2000);
            assertThat(store.countPoints()).isEqualTo(5);
            List<BackfillStore.StoredBatch> pending = store.pending(10);
            assertThat(pending).hasSize(2);
            assertThat(pending.get(0).id()).isEqualTo(first);
            assertThat(pending.get(0).payload()).isEqualTo("{\"a\":1}");
            store.delete(first);
            assertThat(store.pending(10)).hasSize(1);
            assertThat(store.countPoints()).isEqualTo(2);
        }
    }

    @Test
    void purgesExpiredBatches(@TempDir Path directory) {
        try (BackfillStore store = new BackfillStore(directory)) {
            store.append("old", 1, 1000);
            store.append("new", 1, 10_000);
            int removed = store.purgeOlderThan(5_000);
            assertThat(removed).isEqualTo(1);
            assertThat(store.pending(10)).extracting(BackfillStore.StoredBatch::payload)
                    .containsExactly("new");
        }
    }

    @Test
    void keepsDataAcrossReopen(@TempDir Path directory) {
        try (BackfillStore store = new BackfillStore(directory)) {
            store.append("cached", 1, 1000);
        }
        try (BackfillStore reopened = new BackfillStore(directory)) {
            assertThat(reopened.pending(10)).hasSize(1);
        }
    }
}
