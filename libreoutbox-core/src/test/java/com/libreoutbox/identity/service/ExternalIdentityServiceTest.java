// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.libreoutbox.identity.entity.ExternalIdentityLink;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.entity.UserStatus;
import com.libreoutbox.identity.repository.ExternalIdentityLinkRepository;
import com.libreoutbox.identity.repository.UserRepository;
import com.libreoutbox.spi.identity.ExternalIdentity;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ExternalIdentityServiceTest {
    @Mock private ExternalIdentityLinkRepository links;
    @Mock private UserRepository users;

    @Test
    void given_knownIdentity_when_provision_then_linkedUserIsReturned() {
        // GIVEN
        User user = userWithId("a@b.c");
        when(links.findByIssuerAndSubject("saas", "42"))
                .thenReturn(Optional.of(new ExternalIdentityLink(user.getId(), "saas", "42")));
        when(users.findById(user.getId())).thenReturn(Optional.of(user));

        // WHEN
        Optional<UUID> result =
                new ExternalIdentityService(links, users)
                        .provision(new ExternalIdentity("saas", "42", "a@b.c", true, "A"));

        // THEN
        assertThat(result).contains(user.getId());
    }

    @Test
    void given_knownIdentityOfDisabledUser_when_provision_then_empty() {
        // GIVEN
        User user = userWithId("a@b.c");
        user.setStatus(UserStatus.DISABLED);
        when(links.findByIssuerAndSubject("saas", "42"))
                .thenReturn(Optional.of(new ExternalIdentityLink(user.getId(), "saas", "42")));
        when(users.findById(user.getId())).thenReturn(Optional.of(user));

        // WHEN
        Optional<UUID> result =
                new ExternalIdentityService(links, users)
                        .provision(new ExternalIdentity("saas", "42", "a@b.c", true, "A"));

        // THEN
        assertThat(result).isEmpty();
    }

    @Test
    void given_verifiedEmailOfDisabledAccount_when_provision_then_empty() {
        // GIVEN
        User existing = userWithId("ada@example.com");
        existing.setStatus(UserStatus.DISABLED);
        when(links.findByIssuerAndSubject("saas", "42")).thenReturn(Optional.empty());
        when(users.findByEmail("ada@example.com")).thenReturn(Optional.of(existing));

        // WHEN
        Optional<UUID> result =
                new ExternalIdentityService(links, users)
                        .provision(
                                new ExternalIdentity("saas", "42", "ada@example.com", true, "Ada"));

        // THEN
        assertThat(result).isEmpty();
    }

    @Test
    void given_verifiedEmailOfExistingAccount_when_provision_then_existingAccountIsLinked() {
        // GIVEN
        User existing = userWithId("ada@example.com");
        when(links.findByIssuerAndSubject("saas", "42")).thenReturn(Optional.empty());
        when(users.findByEmail("ada@example.com")).thenReturn(Optional.of(existing));

        // WHEN
        Optional<UUID> result =
                new ExternalIdentityService(links, users)
                        .provision(
                                new ExternalIdentity("saas", "42", "Ada@Example.com", true, "Ada"));

        // THEN
        assertThat(result).contains(existing.getId());
    }

    @Test
    void given_unverifiedEmailOfExistingAccount_when_provision_then_separateAccountIsCreated() {
        // GIVEN
        User existing = new User("ada@example.com", "Ada", "hash", false);
        when(links.findByIssuerAndSubject("evil", "1")).thenReturn(Optional.empty());
        when(users.findByEmail("ada@example.com")).thenReturn(Optional.of(existing));
        when(users.existsByEmail("ada@example.com")).thenReturn(true);
        ArgumentCaptor<User> created = ArgumentCaptor.forClass(User.class);
        when(users.save(created.capture())).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        new ExternalIdentityService(links, users)
                .provision(new ExternalIdentity("evil", "1", "ada@example.com", false, null));

        // THEN
        assertThat(created.getValue().getEmail()).isEqualTo("evil+1@external.invalid");
        assertThat(created.getValue().getPasswordHash()).isNull();
    }

    @Test
    void given_newIdentity_when_provision_then_userIsCreatedWithEmailAsFallbackName() {
        // GIVEN
        when(links.findByIssuerAndSubject("saas", "7")).thenReturn(Optional.empty());
        when(users.findByEmail("new@example.com")).thenReturn(Optional.empty());
        when(users.existsByEmail("new@example.com")).thenReturn(false);
        ArgumentCaptor<User> created = ArgumentCaptor.forClass(User.class);
        when(users.save(created.capture())).thenAnswer(invocation -> invocation.getArgument(0));
        when(links.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        new ExternalIdentityService(links, users)
                .provision(new ExternalIdentity("saas", "7", "new@example.com", true, " "));

        // THEN
        assertThat(created.getValue().getDisplayName()).isEqualTo("new@example.com");
        assertThat(created.getValue().isEmailVerified()).isTrue();
    }

    private static User userWithId(String email) {
        User user = new User(email, "Ada", "hash", false);
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());

        return user;
    }
}
