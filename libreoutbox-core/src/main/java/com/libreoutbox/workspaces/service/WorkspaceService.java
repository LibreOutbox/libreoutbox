// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.directory.WorkspaceTracking;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.links.EmailLink;
import com.libreoutbox.common.links.EmailLinkDefaults;
import com.libreoutbox.common.links.EmailLinkTemplates;
import com.libreoutbox.common.links.EmailLinkTemplatesChanged;
import com.libreoutbox.common.security.Role;
import com.libreoutbox.common.validation.EmailLinkTemplateValidator;
import com.libreoutbox.spi.events.WorkspaceCreatedEvent;
import com.libreoutbox.spi.events.WorkspaceDeletedEvent;
import com.libreoutbox.spi.workspaces.WorkspaceCreationPolicy;
import com.libreoutbox.workspaces.api.dto.EmailLinkDefaultsResponse;
import com.libreoutbox.workspaces.api.dto.EmailLinksResponse;
import com.libreoutbox.workspaces.api.dto.TrackingSettingsResponse;
import com.libreoutbox.workspaces.api.dto.UpdateEmailLinksRequest;
import com.libreoutbox.workspaces.api.dto.UpdateTrackingSettingsRequest;
import com.libreoutbox.workspaces.api.dto.UpdateWorkspaceRequest;
import com.libreoutbox.workspaces.api.dto.WorkspaceResponse;
import com.libreoutbox.workspaces.api.dto.WorkspaceSummaryResponse;
import com.libreoutbox.workspaces.entity.Membership;
import com.libreoutbox.workspaces.entity.Workspace;
import com.libreoutbox.workspaces.repository.MembershipRepository;
import com.libreoutbox.workspaces.repository.WorkspaceRepository;
import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Workspace lifecycle. The creator becomes the first owner. */
@Service
@RequiredArgsConstructor
public class WorkspaceService implements WorkspaceDirectory {
    static final String AUDIT_TARGET = "workspace";

    private static final String DEFAULT_TIMEZONE = "UTC";
    private static final String LINKS_FIELD = "links.";

    private final WorkspaceRepository workspaces;
    private final MembershipRepository memberships;
    private final WorkspaceCreationPolicy creationPolicy;
    private final SlugGenerator slugs;
    private final ApplicationEventPublisher events;
    private final EmailLinkDefaults linkDefaults;
    private final EmailLinkTemplateValidator linkValidator;
    private final AuditService audit;
    private final Clock clock;

    @Transactional
    public WorkspaceResponse create(UUID userId, String name, String timezone) {
        long owned = memberships.countByUserIdAndRole(userId, Role.OWNER);
        WorkspaceCreationPolicy.Decision decision = creationPolicy.evaluate(userId, owned);

        if (!decision.allowed()) {
            throw new ApiException(ErrorCode.USAGE_LIMIT_REACHED, decision.message());
        }

        String zone = timezone == null ? DEFAULT_TIMEZONE : timezone;
        Workspace workspace =
                workspaces.saveAndFlush(
                        new Workspace(
                                name.trim(),
                                slugs.unique(name),
                                zone,
                                decision.billingRef(),
                                userId));
        memberships.save(new Membership(workspace.getId(), userId, Role.OWNER));
        events.publishEvent(
                new WorkspaceCreatedEvent(workspace.getId(), userId, workspace.getBillingRef()));

        return toResponse(workspace, Role.OWNER);
    }

    @Transactional(readOnly = true)
    public List<WorkspaceSummaryResponse> listForUser(UUID userId) {
        Map<UUID, Role> roles =
                memberships.findByUserId(userId).stream()
                        .collect(Collectors.toMap(Membership::getWorkspaceId, Membership::getRole));

        return workspaces.findByIdInAndDeletedAtIsNullOrderByNameAsc(roles.keySet()).stream()
                .map(w ->
                        new WorkspaceSummaryResponse(
                                w.getId(), w.getName(), w.getSlug(), roles.get(w.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public WorkspaceResponse get(UUID workspaceId, Role callerRole) {
        return toResponse(requireActive(workspaceId), callerRole);
    }

    @Transactional
    public WorkspaceResponse update(
            UUID workspaceId, UpdateWorkspaceRequest request, Role callerRole) {
        Workspace workspace = requireActive(workspaceId);

        if (request.name() != null) {
            workspace.setName(request.name().trim());
        }

        if (request.timezone() != null) {
            workspace.setTimezone(request.timezone());
        }

        if (request.tracking() != null) {
            applyTracking(workspace, request.tracking());
        }

        if (request.links() != null) {
            applyLinks(workspace, request.links());
        }

        return toResponse(workspace, callerRole);
    }

    /**
     * Soft-deletes the workspace: it disappears from every workspace lookup, and in the same
     * transaction its API keys are revoked; after commit the sequence engine's process instances
     * and deployments are removed. Other data stays in the database, unreachable.
     */
    @Transactional
    public void delete(UUID workspaceId) {
        Workspace workspace = requireActive(workspaceId);
        workspace.setDeletedAt(clock.instant());
        events.publishEvent(
                new WorkspaceDeletedEvent(workspace.getId(), workspace.getBillingRef()));
    }

    /**
     * Locks the active workspace row until the caller's transaction ends, so changes that check a
     * rule across the workspace's members (at least one owner) run one at a time.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Workspace lockActive(UUID workspaceId) {
        return workspaces
                .findLockedActiveById(workspaceId)
                .orElseThrow(() -> ApiException.notFound("Workspace"));
    }

    @Transactional(readOnly = true)
    public Workspace requireActive(UUID workspaceId) {
        return workspaces
                .findByIdAndDeletedAtIsNull(workspaceId)
                .orElseThrow(() -> ApiException.notFound("Workspace"));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isActive(UUID workspaceId) {
        return workspaces.existsByIdAndDeletedAtIsNull(workspaceId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WorkspaceInfo> find(UUID workspaceId) {
        return workspaces
                .findByIdAndDeletedAtIsNull(workspaceId)
                .map(w ->
                        new WorkspaceInfo(
                                w.getId(),
                                w.getName(),
                                w.getTimezone(),
                                w.getBillingRef(),
                                w.tracking(),
                                w.links()));
    }

    private static void applyTracking(Workspace workspace, UpdateTrackingSettingsRequest request) {
        if (request.marketingOpens() != null) {
            workspace.setTrackMarketingOpens(request.marketingOpens());
        }

        if (request.marketingClicks() != null) {
            workspace.setTrackMarketingClicks(request.marketingClicks());
        }

        if (request.transactionalOpens() != null) {
            workspace.setTrackTransactionalOpens(request.transactionalOpens());
        }

        if (request.transactionalClicks() != null) {
            workspace.setTrackTransactionalClicks(request.transactionalClicks());
        }
    }

    /**
     * Applies the changed link templates: an omitted field ({@code null}) is unchanged, an explicit
     * {@code null} or blank value resets the link. Every template sent is validated before anything
     * changes; a real change is audited and evicts the cached links after commit.
     */
    private void applyLinks(Workspace workspace, UpdateEmailLinksRequest request) {
        Map<EmailLink, Optional<String>> changes = linkChanges(request);
        EmailLinkTemplates current = workspace.links();
        Map<EmailLink, String> updated = new EnumMap<>(EmailLink.class);

        for (EmailLink link : EmailLink.values()) {
            Optional<String> change = changes.get(link);
            updated.put(link, change == null ? current.get(link) : change.orElse(null));
        }

        EmailLinkTemplates templates =
                new EmailLinkTemplates(
                        updated.get(EmailLink.ONE_CLICK_UNSUBSCRIBE),
                        updated.get(EmailLink.UNSUBSCRIBE),
                        updated.get(EmailLink.OPEN_TRACKING),
                        updated.get(EmailLink.CLICK_TRACKING),
                        updated.get(EmailLink.PROVIDER_FEEDBACK));

        if (templates.equals(current)) {
            return;
        }

        Map<EmailLink, String> set = new EnumMap<>(EmailLink.class);
        changes.forEach((link, change) -> change.ifPresent(template -> set.put(link, template)));
        linkValidator.validate(set, LINKS_FIELD);
        updated.forEach(workspace::setLink);
        audit.record(workspace.getId(), "workspace.links_updated", AUDIT_TARGET, workspace.getId());
        events.publishEvent(new EmailLinkTemplatesChanged(workspace.getId()));
    }

    /** The fields that were sent, trimmed; an empty value means reset. */
    private static Map<EmailLink, Optional<String>> linkChanges(UpdateEmailLinksRequest request) {
        Map<EmailLink, Optional<String>> changes = new EnumMap<>(EmailLink.class);
        request.sent()
                .forEach((link, template) ->
                        changes.put(
                                link,
                                Optional.ofNullable(template)
                                        .map(String::trim)
                                        .filter(value -> !value.isEmpty())));

        return changes;
    }

    private WorkspaceResponse toResponse(Workspace workspace, Role role) {
        return new WorkspaceResponse(
                workspace.getId(),
                workspace.getName(),
                workspace.getSlug(),
                workspace.getTimezone(),
                role,
                trackingResponse(workspace.tracking()),
                linksResponse(workspace.links()),
                linkDefaultsResponse(),
                workspace.getCreatedAt());
    }

    private static EmailLinksResponse linksResponse(EmailLinkTemplates links) {
        return new EmailLinksResponse(
                links.oneClickUnsubscribeUrl(),
                links.unsubscribeUrl(),
                links.openTrackingUrl(),
                links.clickTrackingUrl(),
                links.providerFeedbackUrl());
    }

    private EmailLinkDefaultsResponse linkDefaultsResponse() {
        return new EmailLinkDefaultsResponse(
                linkDefaults.template(EmailLink.ONE_CLICK_UNSUBSCRIBE),
                linkDefaults.template(EmailLink.UNSUBSCRIBE),
                linkDefaults.template(EmailLink.OPEN_TRACKING),
                linkDefaults.template(EmailLink.CLICK_TRACKING),
                linkDefaults.template(EmailLink.PROVIDER_FEEDBACK));
    }

    private static TrackingSettingsResponse trackingResponse(WorkspaceTracking tracking) {
        return new TrackingSettingsResponse(
                tracking.marketingOpens(),
                tracking.marketingClicks(),
                tracking.transactionalOpens(),
                tracking.transactionalClicks());
    }
}
