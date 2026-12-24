package com.bms.platform.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.platform.shared.error.BizException;
import org.junit.jupiter.api.Test;

class PageParamsTest {

    @Test
    void of_whenParamsMissing_shouldUseDefaults() {
        PageParams params = PageParams.of(null, null, null);

        assertThat(params.page()).isEqualTo(1);
        assertThat(params.size()).isEqualTo(20);
        assertThat(params.sortField()).isNull();
        assertThat(params.descending()).isFalse();
    }

    @Test
    void of_whenSizeTooLarge_shouldClampToMax() {
        assertThat(PageParams.of(2, 1_000, null).size()).isEqualTo(PageParams.MAX_SIZE);
    }

    @Test
    void of_whenPageBelowOne_shouldFallbackToOne() {
        assertThat(PageParams.of(0, 10, null).page()).isEqualTo(1);
    }

    @Test
    void of_whenSortDesc_shouldParseFieldAndDirection() {
        PageParams params = PageParams.of(1, 20, "created_at,desc");

        assertThat(params.sortField()).isEqualTo("created_at");
        assertThat(params.descending()).isTrue();
        assertThat(params.direction()).isEqualTo("desc");
    }

    @Test
    void of_whenSortHasInjection_shouldReject() {
        assertThatThrownBy(() -> PageParams.of(1, 20, "id;drop table point"))
                .isInstanceOf(BizException.class);
    }

    @Test
    void offset_shouldBeZeroBased() {
        assertThat(PageParams.of(3, 20, null).offset()).isEqualTo(40L);
    }
}
