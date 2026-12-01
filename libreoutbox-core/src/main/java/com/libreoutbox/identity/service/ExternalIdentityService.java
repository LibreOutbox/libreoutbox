// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.validation.EmailAddresses;
import com.libreoutbox.identity.entity.ExternalIdentityLink;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.repository.ExternalIdentityLinkRepository;
import com.libreoutbox.identity.repository.UserRepository;
import com.libreoutbox.spi.identity.ExternalIdentity;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Maps external identities to local users, creating the user on first sight. An existing account is
 * linked only when the provider verified the email. Disabled users are not authenticated.
 */
@Service
@RequiredArgsConstructor
public class ExternalIdentityService {
    private final ExternalIdentityLinkRepository links;
    private final UserRepository users;

    /** The id of the identity's local user, or empty when that user is disabled. */
    @Transactional
    public Optional<UUID> provision(ExternalIdentity identity) {
        Optional<User> user =
                links.findByIssuerAndSubject(identity.issuer(), identity.subject())
                        .map(existing -> users.findById(existing.getUserId()))
                        .orElseGet(() -> Optional.of(link(identity)));

        return user.filter(User::isActive).map(User::getId);
    }

    private User link(ExternalIdentity identity) {
        String email = EmailAddresses.normalize(identity.email());
        User user =
                (email == null || email.isBlank()
                                ? Optional.<User>empty()
                                : users.findByEmail(email))
                        .filter(existing -> identity.emailVerified())
                        .orElseGet(() -> createUser(identity, email));
        links.save(new ExternalIdentityLink(user.getId(), identity.issuer(), identity.subject()));

        return user;
    }

    private User createUser(ExternalIdentity identity, String email) {
        String displayName =
                identity.displayName() == null || identity.displayName().isBlank()
                        ? email
                        : identity.displayName();
        // When an unverified email collides with an existing account, keep the accounts apart.
        String uniqueEmail =
                users.existsByEmail(email)
                        ? identity.issuer() + "+" + identity.subject() + "@external.invalid"
                        : email;

        return users.save(new User(uniqueEmail, displayName, null, identity.emailVerified()));
    }
}
