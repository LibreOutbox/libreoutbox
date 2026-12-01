// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.mapper;

import com.libreoutbox.audiences.api.dto.AudienceContactResponse;
import com.libreoutbox.audiences.api.dto.AudienceEstimateResponse;
import com.libreoutbox.audiences.api.dto.AudienceResponse;
import com.libreoutbox.audiences.entity.Audience;
import com.libreoutbox.audiences.model.AudienceEstimate;
import com.libreoutbox.audiences.model.AudienceSnapshot;
import com.libreoutbox.contacts.model.ContactSnapshot;

/** Maps audiences to snapshots and API responses. */
public final class AudienceMapper {
    private AudienceMapper() {}

    public static AudienceResponse toResponse(Audience audience) {
        return new AudienceResponse(
                audience.getId(),
                audience.getKey(),
                audience.getName(),
                audience.getDescription(),
                audience.getDefinition(),
                audience.getArchivedAt(),
                audience.getCreatedAt(),
                audience.getUpdatedAt());
    }

    public static AudienceSnapshot toSnapshot(Audience audience) {
        return new AudienceSnapshot(
                audience.getId(),
                audience.getWorkspaceId(),
                audience.getKey(),
                audience.getName(),
                audience.getDefinition(),
                audience.getArchivedAt());
    }

    public static AudienceEstimateResponse toResponse(AudienceEstimate estimate) {
        return new AudienceEstimateResponse(
                estimate.matched(),
                estimate.eligible(),
                estimate.excludedUnsubscribed(),
                estimate.excludedSuppressed());
    }

    public static AudienceContactResponse toResponse(ContactSnapshot contact) {
        return new AudienceContactResponse(
                contact.id(), contact.email(), contact.externalId(), contact.attributes());
    }
}
