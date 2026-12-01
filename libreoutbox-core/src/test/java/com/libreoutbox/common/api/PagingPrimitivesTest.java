// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class PagingPrimitivesTest {
    private static final SortPolicy POLICY = SortPolicy.newestFirst("key");

    @Test
    void given_unsortedPage_when_apply_then_defaultSortWithIdTieBreaker() {
        // WHEN
        Pageable pageable = POLICY.apply(PageRequest.of(2, 10));

        // THEN
        assertThat(pageable.getPageNumber()).isEqualTo(2);
        assertThat(pageable.getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.DESC);
        assertThat(pageable.getSort().getOrderFor("id").getDirection())
                .isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void given_allowedSort_when_apply_then_keptWithTieBreaker() {
        // WHEN
        Pageable pageable = POLICY.apply(PageRequest.of(0, 5, Sort.by("key")));

        // THEN
        assertThat(pageable.getSort().getOrderFor("key")).isNotNull();
        assertThat(pageable.getSort().getOrderFor("createdAt")).isNull();
        assertThat(pageable.getSort().getOrderFor("id").getDirection())
                .isEqualTo(Sort.Direction.ASC);
    }

    @Test
    void given_unindexedSort_when_apply_then_validationFailedOnSort() {
        // WHEN
        ApiException failure =
                catchThrowableOfType(
                        ApiException.class,
                        () -> POLICY.apply(PageRequest.of(0, 5, Sort.by("html"))));

        // THEN
        assertThat(failure.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(failure.fieldErrors().getFirst().field()).isEqualTo("sort");
    }

    @Test
    void given_cursor_when_encodedAndParsed_then_samePosition() {
        // GIVEN
        KeysetCursor cursor =
                new KeysetCursor(Instant.parse("2026-01-02T03:04:05.123456Z"), UUID.randomUUID());

        // WHEN
        KeysetCursor parsed = KeysetCursor.parse(cursor.encode());

        // THEN
        assertThat(parsed).isEqualTo(cursor);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-cursor", "MV8y", "eHl6X2FiY19kZWY"})
    void given_malformedCursor_when_parse_then_validationFailedOnCursor(String cursor) {
        // WHEN
        ApiException keyset =
                catchThrowableOfType(ApiException.class, () -> KeysetCursor.parse(cursor));
        ApiException id = catchThrowableOfType(ApiException.class, () -> IdCursor.parse(cursor));

        // THEN
        assertThat(keyset.fieldErrors().getFirst().field()).isEqualTo("cursor");
        assertThat(id.fieldErrors().getFirst().field()).isEqualTo("cursor");
    }

    @Test
    void given_idCursor_when_encodedAndParsed_then_sameId() {
        // GIVEN
        UUID id = UUID.randomUUID();

        // WHEN
        UUID parsed = IdCursor.parse(IdCursor.encode(id));

        // THEN
        assertThat(parsed).isEqualTo(id);
        assertThat(IdCursor.parse(null)).isNull();
        assertThat(IdCursor.parse(" ")).isNull();
    }

    @Test
    void given_moreRowsThanLimit_when_keysetPage_then_cursorAfterLastReturnedRow() {
        // GIVEN
        Instant at = Instant.parse("2026-01-01T00:00:00Z");
        List<UUID> rows = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        // WHEN
        PageResponse<UUID> page = KeysetPages.of(rows, 2, row -> at, row -> row, row -> row);
        PageResponse<UUID> last =
                KeysetPages.of(rows.subList(0, 2), 2, row -> at, row -> row, row -> row);

        // THEN
        assertThat(page.items()).containsExactly(rows.get(0), rows.get(1));
        assertThat(page.page().hasNext()).isTrue();
        assertThat(KeysetCursor.parse(page.page().nextCursor()).id()).isEqualTo(rows.get(1));
        assertThat(page.page().number()).isNull();
        assertThat(last.page().hasNext()).isFalse();
        assertThat(last.page().nextCursor()).isNull();
    }

    @ParameterizedTest
    @CsvSource(
            value = {"NULL,20", "0,20", "-3,20", "50,50", "1000,100"},
            nullValues = "NULL")
    void given_requestedSize_when_clamp_then_bounded(Integer requested, int expected) {
        // GIVEN
        PaginationProperties properties = new PaginationProperties(20, 100);

        // WHEN
        int size = new CursorRequest(null, requested).limit(properties);

        // THEN
        assertThat(size).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "123e4567-e89b-12d3-a456-426614174000,true,false,true",
        "ada@example.com,false,true,true",
        "welcome-mail,false,false,true",
        "two words,false,false,false"
    })
    void given_query_when_classified_then_kindFlagsMatch(
            String q, boolean uuid, boolean email, boolean token) {
        // WHEN
        SearchTerm term = SearchTerm.of("  " + q + " ").orElseThrow();

        // THEN
        assertThat(term.value()).isEqualTo(q);
        assertThat(term.isUuid()).isEqualTo(uuid);
        assertThat(term.isEmail()).isEqualTo(email);
        assertThat(term.isToken()).isEqualTo(token);
    }

    @Test
    void given_wildcards_when_prefixPattern_then_escaped() {
        // WHEN
        String pattern = SearchTerm.prefixPattern("50%_off\\");

        // THEN
        assertThat(pattern).isEqualTo("50\\%\\_off\\\\%");
        assertThat(SearchTerm.of(" ")).isEmpty();
        assertThat(SearchTerm.of("x".repeat(400)).orElseThrow().value())
                .hasSize(SearchTerm.MAX_LENGTH);
    }
}
