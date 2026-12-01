// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.links;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.directory.WorkspaceDirectory.WorkspaceInfo;
import com.libreoutbox.common.directory.WorkspaceTracking;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EmailLinksTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private final WorkspaceDirectory workspaces = mock(WorkspaceDirectory.class);
    private final Clock clock = mock(Clock.class);
    private final EmailLinks links =
            new EmailLinks(workspaces, new EmailLinkDefaults(TestProperties.defaults()), clock);

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(NOW);
    }

    @Test
    void given_cachedWorkspace_when_buildingManyLinks_then_workspaceIsReadOnce() {
        // GIVEN
        workspaceWithUnsubscribe(WORKSPACE, "https://links.example1.com/u/{token}");

        // WHEN
        String first = links.unsubscribe(WORKSPACE, "a");
        String second = links.oneClickUnsubscribe(WORKSPACE, "b");
        String third = links.click(WORKSPACE, "c", 1);
        links.open(WORKSPACE, "d");
        links.providerFeedback(WORKSPACE, "e");
        links.previewUnsubscribe(WORKSPACE);

        // THEN
        assertThat(first).isEqualTo("https://links.example1.com/u/a");
        assertThat(second).isEqualTo("http://localhost:3000/api/u/b");
        assertThat(third).isEqualTo("http://localhost:3000/api/t/c/c/1");
        verify(workspaces, times(1)).find(WORKSPACE);
    }

    @Test
    void given_twoWorkspaces_when_buildingLinks_then_eachUsesItsOwnTemplates() {
        // GIVEN
        workspaceWithUnsubscribe(WORKSPACE, "https://links.example1.com/u/{token}");
        when(workspaces.find(OTHER)).thenReturn(Optional.empty());

        // WHEN
        String first = links.unsubscribe(WORKSPACE, "a");
        String other = links.unsubscribe(OTHER, "a");

        // THEN
        assertThat(first).isEqualTo("https://links.example1.com/u/a");
        assertThat(other).isEqualTo("http://localhost:3000/api/u/a");
    }

    @Test
    void given_changeEvent_when_buildingLinks_then_templatesAreReadAgain() {
        // GIVEN
        workspaceWithUnsubscribe(WORKSPACE, "https://links.example1.com/u/{token}");
        links.unsubscribe(WORKSPACE, "a");
        workspaceWithUnsubscribe(WORKSPACE, "https://links.example1.com/new/{token}");

        // WHEN
        String beforeEvent = links.unsubscribe(WORKSPACE, "a");
        links.onChanged(new EmailLinkTemplatesChanged(WORKSPACE));
        String afterEvent = links.unsubscribe(WORKSPACE, "a");

        // THEN
        assertThat(beforeEvent).isEqualTo("https://links.example1.com/u/a");
        assertThat(afterEvent).isEqualTo("https://links.example1.com/new/a");
    }

    @Test
    void given_expiredEntry_when_buildingLinks_then_templatesAreReadAgain() {
        // GIVEN
        workspaceWithUnsubscribe(WORKSPACE, "https://links.example1.com/u/{token}");
        links.unsubscribe(WORKSPACE, "a");
        workspaceWithUnsubscribe(WORKSPACE, "https://links.example1.com/new/{token}");

        // WHEN
        when(clock.instant()).thenReturn(NOW.plus(EmailLinks.TTL).minusMillis(1));
        String fresh = links.unsubscribe(WORKSPACE, "a");
        when(clock.instant()).thenReturn(NOW.plus(EmailLinks.TTL));
        String expired = links.unsubscribe(WORKSPACE, "a");

        // THEN
        assertThat(fresh).isEqualTo("https://links.example1.com/u/a");
        assertThat(expired).isEqualTo("https://links.example1.com/new/a");
    }

    private void workspaceWithUnsubscribe(UUID workspaceId, String template) {
        when(workspaces.find(workspaceId))
                .thenReturn(
                        Optional.of(
                                new WorkspaceInfo(
                                        workspaceId,
                                        "Acme",
                                        "UTC",
                                        null,
                                        WorkspaceTracking.DEFAULTS,
                                        new EmailLinkTemplates(null, template, null, null, null))));
    }
}
