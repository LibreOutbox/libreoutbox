// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.validation;

import com.libreoutbox.audiences.model.AudienceSnapshot;
import com.libreoutbox.audiences.service.AudienceService;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.providers.service.ProviderResolver;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateSummary;
import com.libreoutbox.templates.service.TemplateRenderingService;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Checks that the template, audience and provider a campaign references belong to the workspace and
 * can be used, answering {@code VALIDATION_FAILED} with a field error otherwise. Field codes:
 * {@code NOT_FOUND}, {@code NOT_PUBLISHED}, {@code NOT_MARKETING}, {@code ARCHIVED} and {@code
 * UNAVAILABLE}.
 */
@Component
@RequiredArgsConstructor
public class CampaignReferenceValidator {
    private final TemplateRenderingService templates;
    private final AudienceService audiences;
    private final ProviderResolver providers;

    /** The template, which must be published with the {@code MARKETING} category. */
    public TemplateSummary requireMarketingTemplate(UUID workspaceId, UUID templateId) {
        Optional<TemplateSummary> template = templates.find(workspaceId, templateId);

        if (template.isEmpty()) {
            throw ApiException.invalidField("templateId", "NOT_FOUND", "template was not found");
        }

        if (template.get().publishedRevisionId() == null) {
            throw ApiException.invalidField(
                    "templateId", "NOT_PUBLISHED", "template has not been published");
        }

        if (template.get().publishedCategory() != TemplateCategory.MARKETING) {
            throw ApiException.invalidField(
                    "templateId", "NOT_MARKETING", "campaigns can only send MARKETING templates");
        }

        return template.get();
    }

    /** The audience, which must not be archived. */
    public AudienceSnapshot requireAudience(UUID workspaceId, UUID audienceId) {
        Optional<AudienceSnapshot> audience = audiences.find(workspaceId, audienceId);

        if (audience.isEmpty()) {
            throw ApiException.invalidField("audienceId", "NOT_FOUND", "audience was not found");
        }

        if (audience.get().archivedAt() != null) {
            throw ApiException.invalidField(
                    "audienceId", "ARCHIVED", "archived audiences cannot be used");
        }

        return audience.get();
    }

    /** A given provider must exist in the workspace and be enabled; null means the default. */
    public void requireProvider(UUID workspaceId, UUID providerId) {
        if (providerId != null && !providers.isUsable(workspaceId, providerId)) {
            throw ApiException.invalidField(
                    "providerId",
                    "UNAVAILABLE",
                    "provider was not found, is disabled or is not allowed");
        }
    }
}
