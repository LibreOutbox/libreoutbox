// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.sequences.engine.SequenceEngine;
import com.libreoutbox.sequences.entity.SequenceRun;
import com.libreoutbox.sequences.entity.SequenceVersion;
import com.libreoutbox.sequences.model.Reentry;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.repository.SequenceRepository;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceVersionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SequenceEnrolmentTest {
    private static final Instant NOW = Instant.parse("2026-11-29T10:00:00Z");
    private static final UUID WORKSPACE = UUID.fromString("018f0000-0000-7000-8000-000000000001");
    private static final UUID SEQUENCE = UUID.fromString("018f0000-0000-7000-8000-0000000000f1");
    private static final UUID CONTACT = UUID.fromString("018f0000-0000-7000-8000-0000000000c1");

    private final SequenceRunRepository runs = mock(SequenceRunRepository.class);
    private final ContactService contacts = mock(ContactService.class);
    private final SequenceEnrolment enrolment =
            new SequenceEnrolment(
                    mock(SequenceRepository.class),
                    mock(SequenceVersionRepository.class),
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
        Optional<SequenceRun> run =
                enrolment.enrolLocked(version, CONTACT, Map.of(), null, Map.of());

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
        Optional<SequenceRun> run =
                enrolment.enrolLocked(version, CONTACT, Map.of(), null, Map.of());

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
        Optional<SequenceRun> run =
                enrolment.enrolLocked(version, CONTACT, Map.of(), null, Map.of());

        // THEN
        assertThat(run).isPresent();
        verify(contacts, never()).lock(any(), any());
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
