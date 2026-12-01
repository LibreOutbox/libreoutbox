// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.engine;

import com.libreoutbox.audiences.model.Eligibility;
import com.libreoutbox.common.predicate.Predicates;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import java.util.Map;

/**
 * Evaluates an audience definition for one contact in Java, so evaluation is identical on every
 * database. A contact is eligible when it matches the predicate, is subscribed, is {@code ACTIVE}
 * and its address is not suppressed.
 */
public final class AudienceEvaluator {
    private AudienceEvaluator() {}

    /**
     * Classifies one contact.
     *
     * @param definition a validated predicate over {@code contact.*}; empty matches everyone
     * @param contact the contact
     * @param contactVariables the contact's {@code contact.*} variables
     * @param suppressed whether the contact's address is on the suppression list
     */
    public static Eligibility evaluate(
            Map<String, Object> definition,
            ContactSnapshot contact,
            Map<String, Object> contactVariables,
            boolean suppressed) {
        if (!Predicates.matches(definition, Map.of("contact", contactVariables))) {
            return Eligibility.NOT_MATCHED;
        }

        if (!contact.subscribed() || contact.status() == ContactStatus.UNSUBSCRIBED) {
            return Eligibility.UNSUBSCRIBED;
        }

        if (suppressed || contact.status() != ContactStatus.ACTIVE) {
            return Eligibility.SUPPRESSED;
        }

        return Eligibility.ELIGIBLE;
    }
}
