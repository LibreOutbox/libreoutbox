// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.directory.UserDirectory;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.validation.EmailAddresses;
import com.libreoutbox.identity.api.dto.UserResponse;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.repository.UserRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** User accounts and profile lookups. */
@Service
@RequiredArgsConstructor
public class UserService implements UserDirectory {
    private final UserRepository users;
    private final PasswordHasher passwordHasher;
    private final LoginThrottleService throttle;

    /** Creates a built-in account; fails with a field error if the email is taken. */
    @Transactional
    public User register(String email, String password, String displayName) {
        String normalized = EmailAddresses.normalize(email);

        if (users.existsByEmail(normalized)) {
            throw ApiException.invalidField("email", "TAKEN", "is already registered");
        }

        return users.save(
                new User(normalized, displayName.trim(), passwordHasher.hash(password), false));
    }

    @Transactional(readOnly = true)
    public User require(UUID userId) {
        return users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
    }

    @Transactional
    public UserResponse updateProfile(UUID userId, String displayName) {
        User user = require(userId);
        user.setDisplayName(displayName.trim());

        return toResponse(user);
    }

    /**
     * Verifies the current password and stores the new one. Wrong current passwords count against
     * the account's sign-in throttle, like failed sign-ins.
     */
    @Transactional
    public void changePassword(UUID userId, String currentPassword, String newPassword) {
        User user = require(userId);
        List<String> keys = throttle.accountKeys(user.getEmail());
        throttle.check(keys);

        if (!passwordHasher.matches(currentPassword, user.getPasswordHash())) {
            throttle.recordFailure(keys);

            throw ApiException.invalidField("currentPassword", "INCORRECT", "is incorrect");
        }

        throttle.reset(user.getEmail());
        user.setPasswordHash(passwordHasher.hash(newPassword));
    }

    public static UserResponse toResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getDisplayName());
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, UserSummary> findAll(Collection<UUID> userIds) {
        return users.findAllById(userIds).stream()
                .map(UserService::toSummary)
                .collect(Collectors.toMap(UserSummary::id, Function.identity()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserSummary> find(UUID userId) {
        return users.findById(userId).map(UserService::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isActive(UUID userId) {
        return users.findById(userId).map(User::isActive).orElse(false);
    }

    private static UserSummary toSummary(User user) {
        return new UserSummary(
                user.getId(), user.getEmail(), user.getDisplayName(), user.isEmailVerified());
    }
}
