package io.github.animusxov.dispatch.common.pagination;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PageSizeTest {

    @Test
    void defaultsAndClamps() {
        assertThat(PageSize.clamp(null)).isEqualTo(50);
        assertThat(PageSize.clamp(10)).isEqualTo(10);
        assertThat(PageSize.clamp(0)).isEqualTo(1);
        assertThat(PageSize.clamp(5000)).isEqualTo(200);
    }
}
