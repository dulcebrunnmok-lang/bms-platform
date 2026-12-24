package com.bms.platform.shared.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.platform.shared.error.BizException;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class BmsTenantLineHandlerTest {

    private final BmsTenantLineHandler handler =
            new BmsTenantLineHandler(Set.of("flyway_schema_history", "UNIT_DEF"));

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void getTenantId_whenContextPresent_shouldReturnProjectId() {
        try (TenantContext.Scope ignored = TenantContext.useProject(7L)) {
            assertThat(handler.getTenantId().toString()).isEqualTo("7");
        }
    }

    @Test
    void getTenantId_whenContextMissing_shouldThrowInsteadOfQueryingAllProjects() {
        assertThatThrownBy(handler::getTenantId)
                .isInstanceOf(BizException.class)
                .hasMessageContaining("X-Project-Id");
    }

    @Test
    void ignoreTable_whenInsideTenantIgnore_shouldBeTrue() {
        TenantIgnore.run(() -> assertThat(handler.ignoreTable("demo_item")).isTrue());
    }

    @Test
    void ignoreTable_whenTableConfiguredAsGlobal_shouldBeTrue() {
        assertThat(handler.ignoreTable("unit_def")).isTrue();
        assertThat(handler.ignoreTable("flyway_schema_history")).isTrue();
    }

    @Test
    void ignoreTable_whenOrdinaryBusinessTable_shouldBeFalse() {
        assertThat(handler.ignoreTable("point")).isFalse();
    }
}
