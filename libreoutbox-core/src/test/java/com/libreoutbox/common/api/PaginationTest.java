// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.Pageable;

class PaginationTest {

    @ParameterizedTest
    @CsvSource({"0,20,0,20", "-5,10,0,10", "3,0,3,1", "1,1000,1,100", "2,-1,2,1"})
    void given_clientParameters_when_paging_then_clamped(
            int page, int size, int expectedPage, int expectedSize) {
        // WHEN
        Pageable pageable = Pagination.newestFirst(page, size);

        // THEN
        assertThat(pageable.getPageNumber()).isEqualTo(expectedPage);
        assertThat(pageable.getPageSize()).isEqualTo(expectedSize);
        assertThat(pageable.getSort().getOrderFor("createdAt")).isNotNull();
    }

    @Test
    void given_missingParameters_when_paging_then_defaults() {
        // WHEN
        Pageable pageable = Pagination.newestFirst(null, null);

        // THEN
        assertThat(pageable.getPageNumber()).isZero();
        assertThat(pageable.getPageSize()).isEqualTo(Pagination.DEFAULT_SIZE);
    }
}
