package com.bms.platform.asset.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 领域不变量 5：空间树、设备组成关系都不允许形成环。
 */
class ParentChainTest {

    private static final Map<Long, Long> PARENTS = Map.of(
            2L, 1L,
            3L, 2L);

    @Test
    void hasCycle_whenChainReachesRoot_shouldReturnFalse() {
        assertThat(ParentChain.hasCycle(3L, PARENTS::get)).isFalse();
        assertThat(ParentChain.hasCycle(1L, PARENTS::get)).isFalse();
    }

    @Test
    void hasCycle_whenNodeIsItsOwnParent_shouldReturnTrue() {
        assertThat(ParentChain.hasCycle(1L, id -> id == 1L ? 1L : null)).isTrue();
    }

    @Test
    void hasCycle_whenLoopExists_shouldReturnTrue() {
        Map<Long, Long> loop = Map.of(1L, 2L, 2L, 3L, 3L, 2L);

        assertThat(ParentChain.hasCycle(1L, loop::get)).isTrue();
    }

    @Test
    void reaches_whenCandidateParentIsSelf_shouldReturnTrue() {
        assertThat(ParentChain.reaches(5L, 5L, id -> null)).isTrue();
    }

    @Test
    void reaches_whenCandidateParentIsDescendant_shouldReturnTrue() {
        // 设备 1 的新父节点是 2，而 2 的父节点是 1：形成环
        assertThat(ParentChain.reaches(1L, 2L, PARENTS::get)).isTrue();
    }

    @Test
    void reaches_whenCandidateParentBelongsToAnotherChain_shouldReturnFalse() {
        assertThat(ParentChain.reaches(3L, 2L, PARENTS::get)).isFalse();
        assertThat(ParentChain.reaches(3L, null, PARENTS::get)).isFalse();
    }
}
