// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

import com.libreoutbox.audiences.api.dto.AudienceContactResponse;
import com.libreoutbox.audiences.entity.Audience;
import com.libreoutbox.audiences.model.AudienceBatch;
import com.libreoutbox.audiences.repository.AudienceRepository;
import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.IdCursor;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AudienceServiceTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID AUDIENCE = UUID.randomUUID();

    @Mock private AudienceRepository audiences;
    @Mock private AudienceEvaluationService evaluation;

    private AudienceService service;

    @BeforeEach
    void setUp() {
        service =
                new AudienceService(
                        audiences,
                        evaluation,
                        new PaginationProperties(20, 100),
                        Clock.systemUTC());
        when(audiences.findByIdAndWorkspaceId(AUDIENCE, WORKSPACE))
                .thenReturn(Optional.of(new Audience(WORKSPACE, "all", "All", null, Map.of())));
    }

    @Test
    void given_moreEligibleThanPageSize_when_contacts_then_fullPageWithCursorAtLastItem() {
        // GIVEN
        List<ContactSnapshot> found = IntStream.range(0, 3).mapToObj(i -> contact()).toList();
        when(evaluation.eligibleAfter(eq(WORKSPACE), any(), isNull(), eq(3)))
                .thenReturn(new AudienceBatch(found, found.getLast().id(), false));

        // WHEN
        PageResponse<AudienceContactResponse> page =
                service.contacts(WORKSPACE, AUDIENCE, new CursorRequest(null, 2));

        // THEN
        assertThat(page.items()).hasSize(2);
        assertThat(page.page().hasNext()).isTrue();
        assertThat(page.page().nextCursor()).isEqualTo(IdCursor.encode(found.get(1).id()));
    }

    @Test
    void given_scanBoundReachedWithoutMatches_when_contacts_then_emptyPageWithScanCursor() {
        // GIVEN
        UUID scanned = UUID.randomUUID();
        when(evaluation.eligibleAfter(eq(WORKSPACE), any(), isNull(), eq(3)))
                .thenReturn(new AudienceBatch(List.of(), scanned, false));

        // WHEN
        PageResponse<AudienceContactResponse> page =
                service.contacts(WORKSPACE, AUDIENCE, new CursorRequest(null, 2));

        // THEN
        assertThat(page.items()).isEmpty();
        assertThat(page.page().hasNext()).isTrue();
        assertThat(page.page().nextCursor()).isEqualTo(IdCursor.encode(scanned));
    }

    @Test
    void given_scanComplete_when_contacts_then_lastPageWithoutCursor() {
        // GIVEN
        List<ContactSnapshot> found = List.of(contact());
        when(evaluation.eligibleAfter(eq(WORKSPACE), any(), isNull(), eq(3)))
                .thenReturn(new AudienceBatch(found, found.getFirst().id(), true));

        // WHEN
        PageResponse<AudienceContactResponse> page =
                service.contacts(WORKSPACE, AUDIENCE, new CursorRequest(null, 2));

        // THEN
        assertThat(page.items()).hasSize(1);
        assertThat(page.page().hasNext()).isFalse();
        assertThat(page.page().nextCursor()).isNull();
    }

    private static ContactSnapshot contact() {
        UUID id = UUID.randomUUID();

        return new ContactSnapshot(
                id,
                WORKSPACE,
                id + "@example.com",
                null,
                true,
                ContactStatus.ACTIVE,
                Map.of(),
                Instant.EPOCH,
                Instant.EPOCH);
    }
}
