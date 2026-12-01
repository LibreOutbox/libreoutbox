// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.audiences.config.AudienceProperties;
import com.libreoutbox.audiences.model.AudienceBatch;
import com.libreoutbox.audiences.model.AudienceEstimate;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.contacts.mapper.ContactMapper;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.contacts.service.SuppressionService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AudienceEvaluationServiceTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final int BATCH = 10;
    private static final Map<String, Object> PRO =
            Map.of("path", "contact.attributes.plan", "op", "eq", "value", "pro");

    @Mock private ContactService contacts;
    @Mock private SuppressionService suppressions;

    private AudienceEvaluationService service;
    private final List<ContactSnapshot> all = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service =
                new AudienceEvaluationService(
                        contacts, suppressions, new AudienceProperties(BATCH));
        lenient()
                .when(contacts.variables(any()))
                .thenAnswer(invocation -> ContactMapper.toVariables(invocation.getArgument(0)));
        lenient()
                .when(contacts.scan(eq(WORKSPACE), any(), anyInt()))
                .thenAnswer(invocation -> batchAfter(invocation.getArgument(1), BATCH));
    }

    @Test
    void given_contactsAcrossBatches_when_estimate_then_everyContactCountedOnce() {
        // GIVEN
        // 25 pro contacts: every 5th unsubscribed, every 7th suppressed; plus 5 free contacts.
        IntStream.range(0, 25).forEach(i -> all.add(contact(i, "pro", i % 5 != 0)));
        IntStream.range(25, 30).forEach(i -> all.add(contact(i, "free", true)));
        when(suppressions.suppressedAmong(eq(WORKSPACE), anyCollection()))
                .thenAnswer(invocation -> suppressedEvery7th(invocation.getArgument(1)));

        // WHEN
        AudienceEstimate estimate = service.estimate(WORKSPACE, PRO);

        // THEN
        assertThat(estimate.matched()).isEqualTo(25);
        assertThat(estimate.excludedUnsubscribed()).isEqualTo(5);
        assertThat(estimate.excludedSuppressed()).isEqualTo(3);
        assertThat(estimate.eligible()).isEqualTo(17);
    }

    @Test
    void given_exactMultipleOfBatchSize_when_estimate_then_scanStopsAfterEmptyBatch() {
        // GIVEN
        IntStream.range(0, 20).forEach(i -> all.add(contact(i, "pro", true)));
        when(suppressions.suppressedAmong(eq(WORKSPACE), anyCollection())).thenReturn(Set.of());

        // WHEN
        AudienceEstimate estimate = service.estimate(WORKSPACE, Map.of());

        // THEN
        assertThat(estimate).isEqualTo(new AudienceEstimate(20, 20, 0, 0));
    }

    @Test
    void given_eligibleContacts_when_eligibleAfterRepeatedly_then_allVisitedOnceInOrder() {
        // GIVEN
        IntStream.range(0, 23).forEach(i -> all.add(contact(i, i % 2 == 0 ? "pro" : "free", true)));
        when(suppressions.suppressedAmong(eq(WORKSPACE), anyCollection())).thenReturn(Set.of());
        List<ContactSnapshot> visited = new ArrayList<>();
        UUID cursor = null;
        AudienceBatch batch;

        // WHEN
        do {
            batch = service.eligibleAfter(WORKSPACE, PRO, cursor, 4);
            visited.addAll(batch.contacts());
            cursor = batch.cursor();
        } while (!batch.done());

        // THEN
        assertThat(visited).hasSize(12);
        assertThat(visited).extracting(ContactSnapshot::id).doesNotHaveDuplicates();
        assertThat(visited.getFirst()).isEqualTo(all.getFirst());
    }

    @Test
    void given_noMatchWithinScanBound_when_eligibleAfter_then_notDoneWithCursorAtBound() {
        // GIVEN
        int bound = AudienceEvaluationService.MAX_BATCHES_PER_STEP * BATCH;
        IntStream.range(0, bound + 5).forEach(i -> all.add(contact(i, "free", true)));
        when(suppressions.suppressedAmong(eq(WORKSPACE), anyCollection())).thenReturn(Set.of());

        // WHEN
        AudienceBatch batch = service.eligibleAfter(WORKSPACE, PRO, null, 4);

        // THEN
        assertThat(batch.contacts()).isEmpty();
        assertThat(batch.done()).isFalse();
        assertThat(batch.cursor()).isEqualTo(all.get(bound - 1).id());
        verify(contacts, times(AudienceEvaluationService.MAX_BATCHES_PER_STEP))
                .scan(eq(WORKSPACE), any(), anyInt());
    }

    @Test
    void given_matchBeyondScanBound_when_eligibleAfterContinues_then_matchFoundOnNextStep() {
        // GIVEN
        int bound = AudienceEvaluationService.MAX_BATCHES_PER_STEP * BATCH;
        IntStream.range(0, bound).forEach(i -> all.add(contact(i, "free", true)));
        all.add(contact(bound, "pro", true));
        when(suppressions.suppressedAmong(eq(WORKSPACE), anyCollection())).thenReturn(Set.of());
        AudienceBatch first = service.eligibleAfter(WORKSPACE, PRO, null, 4);

        // WHEN
        AudienceBatch second = service.eligibleAfter(WORKSPACE, PRO, first.cursor(), 4);

        // THEN
        assertThat(first.contacts()).isEmpty();
        assertThat(first.done()).isFalse();
        assertThat(second.contacts()).containsExactly(all.getLast());
        assertThat(second.done()).isTrue();
    }

    @Test
    void given_invalidDefinition_when_estimate_then_validationFailed() {
        // WHEN
        Throwable thrown =
                catchThrowable(() ->
                        service.estimate(WORKSPACE, Map.of("path", "run.data.x", "op", "exists")));

        // THEN
        assertThat(thrown)
                .isInstanceOfSatisfying(
                        ApiException.class,
                        exception ->
                                assertThat(exception.fieldErrors().getFirst().field())
                                        .isEqualTo("definition"));
    }

    @Test
    void given_nonPositiveLimit_when_eligibleAfter_then_rejected() {
        // WHEN
        Throwable thrown = catchThrowable(() -> service.eligibleAfter(WORKSPACE, PRO, null, 0));

        // THEN
        assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
    }

    private List<ContactSnapshot> batchAfter(UUID after, int limit) {
        int start = after == null ? 0 : indexOf(after) + 1;

        return all.subList(Math.min(start, all.size()), Math.min(start + limit, all.size()));
    }

    private int indexOf(UUID id) {
        for (int index = 0; index < all.size(); index++) {
            if (all.get(index).id().equals(id)) {
                return index;
            }
        }

        throw new IllegalStateException("unknown cursor");
    }

    private static Set<String> suppressedEvery7th(Collection<String> emails) {
        return Set.copyOf(
                emails.stream()
                        .filter(email ->
                                Integer.parseInt(email.substring(1, email.indexOf('@'))) % 7 == 3)
                        .toList());
    }

    private static ContactSnapshot contact(int index, String plan, boolean subscribed) {
        return new ContactSnapshot(
                new UUID(0, index),
                WORKSPACE,
                "c" + index + "@example.com",
                null,
                subscribed,
                subscribed ? ContactStatus.ACTIVE : ContactStatus.UNSUBSCRIBED,
                Map.of("plan", plan),
                Instant.EPOCH,
                Instant.EPOCH);
    }
}
