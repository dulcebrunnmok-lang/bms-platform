package com.bms.platform.asset.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * 空间层级约束（domain-model 4.3）：SITE → BUILDING → FLOOR → ZONE / ROOM。
 */
class SpaceTypeTest {

    @Test
    void canBeRoot_onlySite() {
        assertThat(SpaceType.SITE.canBeRoot()).isTrue();
        assertThat(SpaceType.BUILDING.canBeRoot()).isFalse();
        assertThat(SpaceType.ROOM.canBeRoot()).isFalse();
    }

    @Test
    void canContain_shouldFollowHierarchy() {
        assertThat(SpaceType.SITE.canContain(SpaceType.BUILDING)).isTrue();
        assertThat(SpaceType.SITE.canContain(SpaceType.FLOOR)).isFalse();
        assertThat(SpaceType.BUILDING.canContain(SpaceType.FLOOR)).isTrue();
        assertThat(SpaceType.FLOOR.canContain(SpaceType.ZONE)).isTrue();
        assertThat(SpaceType.FLOOR.canContain(SpaceType.ROOM)).isTrue();
        assertThat(SpaceType.ZONE.canContain(SpaceType.ZONE)).isTrue();
        assertThat(SpaceType.ZONE.canContain(SpaceType.ROOM)).isTrue();
        assertThat(SpaceType.ROOM.canContain(SpaceType.ROOM)).isFalse();
    }
}
