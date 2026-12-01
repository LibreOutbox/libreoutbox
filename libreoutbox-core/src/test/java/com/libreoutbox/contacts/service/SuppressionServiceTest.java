// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.contacts.config.ContactProperties;
import com.libreoutbox.contacts.entity.Suppression;
import com.libreoutbox.contacts.model.EmailSuppressedEvent;
import com.libreoutbox.contacts.model.SuppressionReason;
import com.libreoutbox.contacts.repository.SuppressionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class SuppressionServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final UUID WORKSPACE = UUID.randomUUID();

    @Mock private SuppressionRepository suppressions;
    @Mock private ApplicationEventPublisher events;
    @Mock private AuditService audit;

    private SuppressionService service;

    @BeforeEach
    void setUp() {
        service =
                new SuppressionService(
                        suppressions,
                        new ContactProperties(3),
                        events,
                        audit,
                        Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void given_softBounces_when_belowAndAtThreshold_then_suppressedOnlyAtThreshold() {
        // GIVEN
        Suppression row = new Suppression(WORKSPACE, "ada@example.com");
        when(suppressions.findByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.of(row));

        // WHEN
        service.recordSoftBounce(WORKSPACE, "Ada@example.com");
        service.recordSoftBounce(WORKSPACE, "ada@example.com");
        boolean activeBefore = row.isActive();
        service.recordSoftBounce(WORKSPACE, "ada@example.com");

        // THEN
        assertThat(activeBefore).isFalse();
        assertThat(row.isActive()).isTrue();
        assertThat(row.getReason()).isEqualTo(SuppressionReason.SOFT_BOUNCE);
        assertThat(row.getSuppressedAt()).isEqualTo(NOW);
        verify(events)
                .publishEvent(
                        new EmailSuppressedEvent(
                                WORKSPACE, "ada@example.com", SuppressionReason.SOFT_BOUNCE));
    }

    @ParameterizedTest
    @CsvSource({
        "MANUAL, HARD_BOUNCE, HARD_BOUNCE",
        "HARD_BOUNCE, MANUAL, HARD_BOUNCE",
        "COMPLAINT, HARD_BOUNCE, COMPLAINT",
        "SOFT_BOUNCE, COMPLAINT, COMPLAINT"
    })
    void given_existingSuppression_when_suppressAgain_then_mostSevereReasonKept(
            SuppressionReason existing, SuppressionReason requested, SuppressionReason expected) {
        // GIVEN
        Suppression row = new Suppression(WORKSPACE, "ada@example.com");
        row.suppress(existing, NOW.minusSeconds(60));
        when(suppressions.findByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.of(row));
        when(suppressions.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        service.suppress(WORKSPACE, "ada@example.com", requested);

        // THEN
        assertThat(row.getReason()).isEqualTo(expected);
        assertThat(row.getSuppressedAt()).isEqualTo(NOW.minusSeconds(60));
    }

    @Test
    void given_noEmails_when_suppressedAmong_then_emptyWithoutQuery() {
        // WHEN
        Set<String> suppressed = service.suppressedAmong(WORKSPACE, List.of());

        // THEN
        assertThat(suppressed).isEmpty();
        verifyNoInteractions(suppressions);
    }

    @Test
    void given_mixedCaseEmails_when_suppressedAmong_then_normalizedLookup() {
        // GIVEN
        Suppression row = new Suppression(WORKSPACE, "ada@example.com");
        row.suppress(SuppressionReason.MANUAL, NOW);
        when(suppressions.findByWorkspaceIdAndEmailInAndSuppressedAtIsNotNull(
                        WORKSPACE, List.of("ada@example.com", "bob@example.com")))
                .thenReturn(List.of(row));

        // WHEN
        Set<String> suppressed =
                service.suppressedAmong(WORKSPACE, List.of("ADA@example.com", "bob@example.com"));

        // THEN
        assertThat(suppressed).containsExactly("ada@example.com");
    }

    @Test
    void given_countingRowOnly_when_activeReason_then_empty() {
        // GIVEN
        Suppression row = new Suppression(WORKSPACE, "ada@example.com");
        row.countSoftBounce();
        when(suppressions.findByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.of(row));

        // WHEN
        Optional<SuppressionReason> reason = service.activeReason(WORKSPACE, "ada@example.com");

        // THEN
        assertThat(reason).isEmpty();
        verify(events, never()).publishEvent(any());
    }
}
