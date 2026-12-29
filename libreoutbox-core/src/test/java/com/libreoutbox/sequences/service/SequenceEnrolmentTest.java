// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.events.model.EventRecorded;
import com.libreoutbox.sequences.engine.SequenceEngine;
import com.libreoutbox.sequences.entity.Sequence;
import com.libreoutbox.sequences.entity.SequenceRun;
import com.libreoutbox.sequences.entity.SequenceVersion;
import com.libreoutbox.sequences.model.Reentry;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.model.TriggerDefinition;
import com.libreoutbox.sequences.model.TriggerType;
import com.libreoutbox.sequences.repository.SequenceRepository;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceVersionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SequenceEnrolmentTest {
    private static final Instant NOW = Instant.parse("2026-11-29T10:00:00Z");
    private static final UUID WORKSPACE = UUID.fromString("018f0000-0000-7000-8000-000000000001");
    private static final UUID SEQUENCE = UUID.fromString("018f0000-0000-7000-8000-0000000000f1");
    private static final UUID CONTACT = UUID.fromString("018f0000-0000-7000-8000-0000000000c1");

    private static final Map<String, Object> SUBSCRIBED_TO_PRO =
            Map.of(
                    "all",
                    List.of(
                            Map.of("path", "contact.subscribed", "op", "eq", "value", true),
                            Map.of("path", "event.data.plan", "op", "eq", "value", "pro")));

    private final SequenceRunRepository runs = mock(SequenceRunRepository.class);
    private final ContactService contacts = mock(ContactService.class);
    private final SequenceRepository sequences = mock(SequenceRepository.class);
    private final SequenceVersionRepository versions = mock(SequenceVersionRepository.class);
    private final SequenceEnrolment enrolment =
            new SequenceEnrolment(
                    sequences,
                    versions,
                    runs,
                    mock(SequenceEngine.class),
                    contacts,
                    Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void given_onceReentry_when_enrolLocked_then_contactLockedBeforeTheReentryCheck() {
        // GIVEN
        SequenceVersion version = version(Reentry.ONCE);
        when(contacts.lock(WORKSPACE, CONTACT)).thenReturn(true);
        when(runs.save(any(SequenceRun.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        Optional<SequenceRun> run = enrolment.enrolLocked(version, CONTACT, null, Map.of());

        // THEN
        assertThat(run).isPresent();
        verify(contacts).lock(WORKSPACE, CONTACT);
        verify(runs).existsByWorkspaceIdAndSequenceIdAndContactId(WORKSPACE, SEQUENCE, CONTACT);
    }

    @Test
    void given_erasedContact_when_enrolLocked_then_notEnrolled() {
        // GIVEN
        SequenceVersion version = version(Reentry.AFTER_COMPLETION);
        when(contacts.lock(WORKSPACE, CONTACT)).thenReturn(false);

        // WHEN
        Optional<SequenceRun> run = enrolment.enrolLocked(version, CONTACT, null, Map.of());

        // THEN
        assertThat(run).isEmpty();
        verify(runs, never()).save(any(SequenceRun.class));
    }

    @Test
    void given_concurrentReentry_when_enrolLocked_then_contactNotLocked() {
        // GIVEN
        SequenceVersion version = version(Reentry.CONCURRENT);
        when(runs.save(any(SequenceRun.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        Optional<SequenceRun> run = enrolment.enrolLocked(version, CONTACT, null, Map.of());

        // THEN
        assertThat(run).isPresent();
        verify(contacts, never()).lock(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"true, pro, true", "false, pro, false", "true, free, false"})
    void given_triggerCondition_when_enrol_then_onlyMatchingEventsEnrol(
            boolean subscribed, String plan, boolean enrolled) {
        // GIVEN
        SequenceVersion version = version(Reentry.ONCE);
        published(version, SUBSCRIBED_TO_PRO);
        ContactSnapshot contact = mock(ContactSnapshot.class);
        when(contacts.find(WORKSPACE, CONTACT)).thenReturn(Optional.of(contact));
        when(contacts.variables(contact)).thenReturn(Map.of("subscribed", subscribed));
        when(contacts.lock(WORKSPACE, CONTACT)).thenReturn(true);
        when(runs.save(any(SequenceRun.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        Optional<SequenceRun> run =
                enrolment.enrol(
                        WORKSPACE, SEQUENCE, CONTACT, event(Map.of("plan", plan)), Map.of());

        // THEN
        assertThat(run.isPresent()).isEqualTo(enrolled);
        verify(contacts, times(enrolled ? 1 : 0)).lock(WORKSPACE, CONTACT);
        verify(runs, times(enrolled ? 1 : 0)).save(any(SequenceRun.class));
    }

    @Test
    void given_triggerConditionAndErasedContact_when_enrol_then_notEnrolled() {
        // GIVEN
        SequenceVersion version = version(Reentry.CONCURRENT);
        published(version, SUBSCRIBED_TO_PRO);
        when(contacts.find(WORKSPACE, CONTACT)).thenReturn(Optional.empty());

        // WHEN
        Optional<SequenceRun> run =
                enrolment.enrol(
                        WORKSPACE, SEQUENCE, CONTACT, event(Map.of("plan", "pro")), Map.of());

        // THEN
        assertThat(run).isEmpty();
        verify(runs, never()).save(any(SequenceRun.class));
    }

    @Test
    void given_noTriggerCondition_when_enrol_then_enrolledWithoutContactLookup() {
        // GIVEN
        SequenceVersion version = version(Reentry.CONCURRENT);
        published(version, null);
        when(runs.save(any(SequenceRun.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        Optional<SequenceRun> run =
                enrolment.enrol(WORKSPACE, SEQUENCE, CONTACT, event(Map.of()), Map.of());

        // THEN
        assertThat(run).isPresent();
        verify(contacts, never()).find(any(), any());
    }

    private void published(SequenceVersion version, Map<String, Object> condition) {
        UUID versionId = UUID.randomUUID();
        Sequence sequence = mock(Sequence.class);
        when(sequence.getStatus()).thenReturn(SequenceStatus.ACTIVE);
        when(sequence.getWorkspaceId()).thenReturn(WORKSPACE);
        when(sequence.getPublishedVersionId()).thenReturn(versionId);
        when(sequences.findSharedByIdAndWorkspaceId(SEQUENCE, WORKSPACE))
                .thenReturn(Optional.of(sequence));
        when(versions.findByIdAndWorkspaceId(versionId, WORKSPACE))
                .thenReturn(Optional.of(version));
        TriggerDefinition trigger =
                new TriggerDefinition(
                        TriggerType.EVENT, "user.signed_up", null, null, null, condition);
        when(version.getDefinition().trigger()).thenReturn(trigger);
    }

    private static EventRecorded event(Map<String, Object> data) {
        return new EventRecorded(
                WORKSPACE,
                "evt-1",
                UUID.randomUUID(),
                "user.signed_up",
                CONTACT,
                null,
                data,
                NOW,
                NOW);
    }

    private static SequenceVersion version(Reentry reentry) {
        SequenceDefinition definition = mock(SequenceDefinition.class);
        when(definition.reentry()).thenReturn(reentry);
        when(definition.start()).thenReturn("first");
        SequenceVersion version = mock(SequenceVersion.class);
        when(version.getDefinition()).thenReturn(definition);
        when(version.getWorkspaceId()).thenReturn(WORKSPACE);
        when(version.getSequenceId()).thenReturn(SEQUENCE);
        when(version.getProcessDefinitionId()).thenReturn("definition:1");

        return version;
    }
}
