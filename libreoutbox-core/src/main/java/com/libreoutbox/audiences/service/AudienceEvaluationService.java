// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.service;

import com.libreoutbox.audiences.config.AudienceProperties;
import com.libreoutbox.audiences.engine.AudienceEvaluator;
import com.libreoutbox.audiences.model.AudienceBatch;
import com.libreoutbox.audiences.model.AudienceEstimate;
import com.libreoutbox.audiences.model.Eligibility;
import com.libreoutbox.audiences.validation.AudienceDefinitions;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.contacts.service.SuppressionService;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Evaluates audience definitions over the contacts of a workspace for estimates, the audience
 * contact list, campaigns and scheduled sequences.
 *
 * <p>Predicates are evaluated in Java over keyset-paged batches of contacts (one suppression lookup
 * per batch), so the behaviour is identical on every database. The cost grows linearly with the
 * number of contacts in the workspace: an estimate reads every contact once.
 */
@Service
@RequiredArgsConstructor
public class AudienceEvaluationService {
    /** Contact batches one {@link #eligibleAfter} step reads at most. */
    static final int MAX_BATCHES_PER_STEP = 4;

    private final ContactService contacts;
    private final SuppressionService suppressions;
    private final AudienceProperties properties;

    /** Counts matched, eligible and excluded contacts of a definition. */
    public AudienceEstimate estimate(UUID workspaceId, Map<String, Object> definition) {
        AudienceDefinitions.requireValid(definition);
        Map<Eligibility, Long> counts = new EnumMap<>(Eligibility.class);
        scan(workspaceId, definition, (contact, outcome) -> counts.merge(outcome, 1L, Long::sum));

        long eligible = counts.getOrDefault(Eligibility.ELIGIBLE, 0L);
        long unsubscribed = counts.getOrDefault(Eligibility.UNSUBSCRIBED, 0L);
        long suppressed = counts.getOrDefault(Eligibility.SUPPRESSED, 0L);

        return new AudienceEstimate(
                eligible + unsubscribed + suppressed, eligible, unsubscribed, suppressed);
    }

    /**
     * One step of an incremental scan: scans contacts after {@code cursor} (from the beginning when
     * null) until {@code limit} eligible contacts are found, every contact is scanned, or {@value
     * #MAX_BATCHES_PER_STEP} batches were read. A step therefore costs a bounded number of queries
     * even for a narrow audience; it may return fewer than {@code limit} contacts (possibly none)
     * with {@code done} false, and the caller continues from the returned cursor. Suited to
     * background jobs that process an audience across several transactions.
     */
    public AudienceBatch eligibleAfter(
            UUID workspaceId, Map<String, Object> definition, UUID cursor, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be positive");
        }

        AudienceDefinitions.requireValid(definition);
        List<ContactSnapshot> eligible = new ArrayList<>();
        UUID after = cursor;

        for (int batches = 0; batches < MAX_BATCHES_PER_STEP; batches++) {
            List<ContactSnapshot> batch = contacts.scan(workspaceId, after, batchSize());
            Set<String> suppressed = suppressedIn(workspaceId, batch);

            for (ContactSnapshot contact : batch) {
                after = contact.id();

                if (evaluate(definition, contact, suppressed) == Eligibility.ELIGIBLE) {
                    eligible.add(contact);

                    if (eligible.size() == limit) {
                        return new AudienceBatch(eligible, after, false);
                    }
                }
            }

            if (batch.size() < batchSize()) {
                return new AudienceBatch(eligible, after, true);
            }
        }

        return new AudienceBatch(eligible, after, false);
    }

    private void scan(
            UUID workspaceId,
            Map<String, Object> definition,
            BiConsumer<ContactSnapshot, Eligibility> visitor) {
        UUID after = null;
        List<ContactSnapshot> batch;

        do {
            batch = contacts.scan(workspaceId, after, batchSize());
            Set<String> suppressed = suppressedIn(workspaceId, batch);

            for (ContactSnapshot contact : batch) {
                visitor.accept(contact, evaluate(definition, contact, suppressed));
                after = contact.id();
            }
        } while (batch.size() == batchSize());
    }

    private Eligibility evaluate(
            Map<String, Object> definition, ContactSnapshot contact, Set<String> suppressed) {
        return AudienceEvaluator.evaluate(
                definition,
                contact,
                contacts.variables(contact),
                suppressed.contains(contact.email()));
    }

    private Set<String> suppressedIn(UUID workspaceId, List<ContactSnapshot> batch) {
        return suppressions.suppressedAmong(
                workspaceId, batch.stream().map(ContactSnapshot::email).toList());
    }

    private int batchSize() {
        return properties.scanBatchSize();
    }
}
