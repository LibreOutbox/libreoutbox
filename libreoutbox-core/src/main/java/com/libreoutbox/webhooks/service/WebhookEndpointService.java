// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.ListFilters;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.webhooks.api.dto.CreateWebhookEndpointRequest;
import com.libreoutbox.webhooks.api.dto.UpdateWebhookEndpointRequest;
import com.libreoutbox.webhooks.api.dto.WebhookEndpointResponse;
import com.libreoutbox.webhooks.entity.WebhookEndpoint;
import com.libreoutbox.webhooks.mapper.WebhookEndpointMapper;
import com.libreoutbox.webhooks.model.WebhookTarget;
import com.libreoutbox.webhooks.repository.WebhookEndpointRepository;
import com.libreoutbox.webhooks.validation.WebhookUrlValidator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages webhook endpoints. Signing secrets are write-only. */
@Service
@RequiredArgsConstructor
public class WebhookEndpointService {
    static final String AUDIT_TARGET = "webhook_endpoint";

    private final WebhookEndpointRepository endpoints;
    private final WebhookUrlValidator urlValidator;
    private final WebhookSecrets secrets;
    private final AuditService audit;

    /** A page of endpoints; {@code q} is an exact id or a key prefix. */
    @Transactional(readOnly = true)
    public PageResponse<WebhookEndpointResponse> list(
            UUID workspaceId, @Nullable String q, Pageable pageable) {
        Specification<WebhookEndpoint> filter =
                ListFilters.inWorkspace(
                        workspaceId,
                        ListFilters.idOrKeyPrefix(SearchTerm.of(q).orElse(null), "key"));

        return PageResponse.of(
                endpoints.findAll(filter, pageable), WebhookEndpointMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public WebhookEndpointResponse get(UUID workspaceId, UUID id) {
        return WebhookEndpointMapper.toResponse(require(workspaceId, id));
    }

    @Transactional
    public WebhookEndpointResponse create(UUID workspaceId, CreateWebhookEndpointRequest request) {
        requireUniqueKey(workspaceId, request.key());
        String url = urlValidator.validate(request.url(), "url").toString();
        WebhookEndpoint endpoint =
                endpoints.save(
                        new WebhookEndpoint(
                                workspaceId, request.key(), request.name().trim(), url));
        secrets.store(endpoint, request.signingSecret());
        audit.record(workspaceId, "webhook_endpoint.created", AUDIT_TARGET, endpoint.getId());

        return WebhookEndpointMapper.toResponse(endpoints.saveAndFlush(endpoint));
    }

    @Transactional
    public WebhookEndpointResponse update(
            UUID workspaceId, UUID id, UpdateWebhookEndpointRequest request) {
        WebhookEndpoint endpoint = require(workspaceId, id);

        if (request.key() != null && !request.key().equals(endpoint.getKey())) {
            requireUniqueKey(workspaceId, request.key());
            endpoint.setKey(request.key());
        }

        if (request.name() != null) {
            endpoint.setName(request.name().trim());
        }

        if (request.url() != null) {
            endpoint.setUrl(urlValidator.validate(request.url(), "url").toString());
        }

        if (request.signingSecret() != null) {
            secrets.store(endpoint, request.signingSecret());
        }

        audit.record(workspaceId, "webhook_endpoint.updated", AUDIT_TARGET, id);

        return WebhookEndpointMapper.toResponse(endpoints.saveAndFlush(endpoint));
    }

    @Transactional
    public void delete(UUID workspaceId, UUID id) {
        endpoints.delete(require(workspaceId, id));
        audit.record(workspaceId, "webhook_endpoint.deleted", AUDIT_TARGET, id);
    }

    /** The endpoint with its decrypted secret, for delivery. */
    @Transactional(readOnly = true)
    public Optional<WebhookTarget> target(UUID workspaceId, String key) {
        return endpoints
                .findByWorkspaceIdAndKey(workspaceId, key)
                .map(endpoint ->
                        new WebhookTarget(
                                endpoint.getId(), endpoint.getUrl(), secrets.secret(endpoint)));
    }

    private WebhookEndpoint require(UUID workspaceId, UUID id) {
        return endpoints
                .findByIdAndWorkspaceId(id, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Webhook endpoint"));
    }

    private void requireUniqueKey(UUID workspaceId, String key) {
        if (endpoints.existsByWorkspaceIdAndKey(workspaceId, key)) {
            throw new ApiException(
                    ErrorCode.CONFLICT,
                    "A webhook endpoint with this key already exists.",
                    List.of(new FieldErrorResponse("key", "DUPLICATE", "is already used")));
        }
    }
}
