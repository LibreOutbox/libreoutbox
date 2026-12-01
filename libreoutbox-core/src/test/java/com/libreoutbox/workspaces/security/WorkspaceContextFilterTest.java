// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.error.ErrorResponses;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.common.security.PrincipalType;
import com.libreoutbox.common.security.Role;
import com.libreoutbox.common.security.WorkspaceRoleLookup;
import java.time.Clock;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

class WorkspaceContextFilterTest {
    private static final UUID USER = UUID.randomUUID();
    private static final UUID WORKSPACE = UUID.randomUUID();

    private final WorkspaceRoleLookup roles = mock(WorkspaceRoleLookup.class);
    private final WorkspaceContextFilter filter =
            new WorkspaceContextFilter(roles, new ErrorResponses(Clock.systemUTC()));

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void given_memberHeader_when_filtering_then_principalGetsRoleAndPermissions() throws Exception {
        // GIVEN
        authenticate(LibreOutboxPrincipal.user(USER));
        when(roles.roleOf(USER, WORKSPACE)).thenReturn(Optional.of(Role.EDITOR));
        AtomicReference<LibreOutboxPrincipal> seen = new AtomicReference<>();

        // WHEN
        MockHttpServletResponse response = run(WORKSPACE.toString(), seen);

        // THEN
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seen.get().workspaceId()).isEqualTo(WORKSPACE);
        assertThat(seen.get().role()).isEqualTo(Role.EDITOR);
    }

    @Test
    void given_nonMemberOrMalformedHeader_when_filtering_then_forbiddenAndChainStops()
            throws Exception {
        // GIVEN
        authenticate(LibreOutboxPrincipal.user(USER));
        when(roles.roleOf(USER, WORKSPACE)).thenReturn(Optional.empty());
        AtomicReference<LibreOutboxPrincipal> seen = new AtomicReference<>();

        // WHEN
        MockHttpServletResponse nonMember = run(WORKSPACE.toString(), seen);
        MockHttpServletResponse malformed = run("not-a-uuid", seen);

        // THEN
        assertThat(nonMember.getStatus()).isEqualTo(403);
        assertThat(malformed.getStatus()).isEqualTo(403);
        assertThat(seen.get()).isNull();
    }

    @Test
    void given_apiKeyWithMatchingOrConflictingHeader_when_filtering_then_onlyMatchingPasses()
            throws Exception {
        // GIVEN
        authenticate(
                new LibreOutboxPrincipal(
                        PrincipalType.API_KEY,
                        USER,
                        UUID.randomUUID(),
                        WORKSPACE,
                        null,
                        Set.of(Permission.CONTACTS_READ)));
        AtomicReference<LibreOutboxPrincipal> seen = new AtomicReference<>();

        // WHEN
        MockHttpServletResponse matching = run(WORKSPACE.toString(), seen);
        MockHttpServletResponse conflicting =
                run(UUID.randomUUID().toString(), new AtomicReference<>());

        // THEN
        assertThat(matching.getStatus()).isEqualTo(200);
        assertThat(conflicting.getStatus()).isEqualTo(403);
    }

    @Test
    void given_anonymousOrNoHeader_when_filtering_then_requestPassesUnchanged() throws Exception {
        // GIVEN
        AtomicReference<LibreOutboxPrincipal> seen = new AtomicReference<>();

        // WHEN
        MockHttpServletResponse anonymous = run(WORKSPACE.toString(), seen);
        authenticate(LibreOutboxPrincipal.user(USER));
        MockHttpServletResponse noHeader = run(null, seen);

        // THEN
        assertThat(anonymous.getStatus()).isEqualTo(200);
        assertThat(noHeader.getStatus()).isEqualTo(200);
        assertThat(seen.get().workspaceId()).isNull();
    }

    private MockHttpServletResponse run(String header, AtomicReference<LibreOutboxPrincipal> seen)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/contacts");

        if (header != null) {
            request.addHeader(WorkspaceContextFilter.HEADER, header);
        }

        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(
                request, response, (req, res) -> CurrentPrincipal.find().ifPresent(seen::set));

        return response;
    }

    private static void authenticate(LibreOutboxPrincipal principal) {
        SecurityContextHolder.getContext()
                .setAuthentication(new PrincipalAuthentication(principal));
    }
}
