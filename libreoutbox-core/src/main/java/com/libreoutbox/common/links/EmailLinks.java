// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.links;

import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.directory.WorkspaceDirectory.WorkspaceInfo;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * The single place that builds the links LibreOutbox puts into emails and shows for provider
 * set-up: unsubscribe (body and {@code List-Unsubscribe}), open pixel, click redirect and provider
 * feedback webhook. Each workspace may set a URL template per link; a link without one is
 * LibreOutbox's own endpoint below {@code libreoutbox.public-url}. Never build these links from the
 * public URL anywhere else.
 *
 * <p>Caching: links are built on the delivery path for every message (thousands per second), so a
 * workspace's templates are not read per message. The delivery batch resolves its workspace's
 * {@link WorkspaceEmailLinks} once and builds every link from it; the resolved links are also kept
 * here in a bounded LRU cache keyed by workspace id ({@value #CAPACITY} workspaces, entries tied to
 * their workspace so tenants never share an entry). A change on this node evicts the entry after
 * its transaction commits; other nodes pick it up when the entry expires after {@link #TTL} (no
 * cluster messaging needed, and a short window of old links is harmless because the real endpoints
 * keep accepting every token). One cache miss is one primary-key read of the workspace.
 */
@Component
public class EmailLinks {
    static final int CAPACITY = 10_000;
    static final Duration TTL = Duration.ofSeconds(30);

    private final WorkspaceDirectory workspaces;
    private final EmailLinkDefaults defaults;
    private final Clock clock;
    private final Map<UUID, Cached> cache = Collections.synchronizedMap(new LruMap());

    public EmailLinks(WorkspaceDirectory workspaces, EmailLinkDefaults defaults, Clock clock) {
        this.workspaces = workspaces;
        this.defaults = defaults;
        this.clock = clock;
    }

    /** The resolved links of a workspace (defaults for a workspace that does not exist). */
    public WorkspaceEmailLinks forWorkspace(UUID workspaceId) {
        Instant now = clock.instant();
        Cached cached = cache.get(workspaceId);

        if (cached != null && now.isBefore(cached.expiresAt())) {
            return cached.links();
        }

        EmailLinkTemplates templates =
                workspaces
                        .find(workspaceId)
                        .map(WorkspaceInfo::links)
                        .orElse(EmailLinkTemplates.NONE);
        WorkspaceEmailLinks links = new WorkspaceEmailLinks(defaults, templates);
        cache.put(workspaceId, new Cached(links, now.plus(TTL)));

        return links;
    }

    public String unsubscribe(UUID workspaceId, String token) {
        return forWorkspace(workspaceId).unsubscribe(token);
    }

    public String oneClickUnsubscribe(UUID workspaceId, String token) {
        return forWorkspace(workspaceId).oneClickUnsubscribe(token);
    }

    public String previewUnsubscribe(UUID workspaceId) {
        return forWorkspace(workspaceId).previewUnsubscribe();
    }

    public String open(UUID workspaceId, String token) {
        return forWorkspace(workspaceId).open(token);
    }

    public String click(UUID workspaceId, String token, int index) {
        return forWorkspace(workspaceId).click(token, index);
    }

    public String providerFeedback(UUID workspaceId, String token) {
        return forWorkspace(workspaceId).providerFeedback(token);
    }

    /** Evicts the workspace's links once the change is committed (or at once without one). */
    @TransactionalEventListener(fallbackExecution = true)
    public void onChanged(EmailLinkTemplatesChanged event) {
        cache.remove(event.workspaceId());
    }

    private record Cached(WorkspaceEmailLinks links, Instant expiresAt) {}

    private static final class LruMap extends LinkedHashMap<UUID, Cached> {
        private static final long serialVersionUID = 1L;

        LruMap() {
            super(16, 0.75f, true);
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Cached> eldest) {
            return size() > CAPACITY;
        }
    }
}
