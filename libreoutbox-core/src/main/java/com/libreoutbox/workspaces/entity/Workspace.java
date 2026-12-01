// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.entity;

import com.libreoutbox.common.directory.WorkspaceTracking;
import com.libreoutbox.common.entity.BaseEntity;
import com.libreoutbox.common.links.EmailLink;
import com.libreoutbox.common.links.EmailLinkTemplates;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A tenant: every contact, template, sequence and message belongs to exactly one workspace. */
@Getter
@Setter
@Entity
@Table(name = "workspaces")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Workspace extends BaseEntity {
    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, updatable = false, length = 120)
    private String slug;

    @Column(nullable = false, length = 64)
    private String timezone;

    /** Who pays for the workspace in the hosted edition (for example a billing account id). */
    @Column(name = "billing_ref", length = 100)
    private String billingRef;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "track_marketing_opens", nullable = false)
    private boolean trackMarketingOpens = WorkspaceTracking.DEFAULTS.marketingOpens();

    @Column(name = "track_marketing_clicks", nullable = false)
    private boolean trackMarketingClicks = WorkspaceTracking.DEFAULTS.marketingClicks();

    @Column(name = "track_transactional_opens", nullable = false)
    private boolean trackTransactionalOpens = WorkspaceTracking.DEFAULTS.transactionalOpens();

    @Column(name = "track_transactional_clicks", nullable = false)
    private boolean trackTransactionalClicks = WorkspaceTracking.DEFAULTS.transactionalClicks();

    @Column(name = "link_one_click_unsubscribe_url", length = 500)
    private String linkOneClickUnsubscribeUrl;

    @Column(name = "link_unsubscribe_url", length = 500)
    private String linkUnsubscribeUrl;

    @Column(name = "link_open_tracking_url", length = 500)
    private String linkOpenTrackingUrl;

    @Column(name = "link_click_tracking_url", length = 500)
    private String linkClickTrackingUrl;

    @Column(name = "link_provider_feedback_url", length = 500)
    private String linkProviderFeedbackUrl;

    public Workspace(String name, String slug, String timezone, String billingRef, UUID createdBy) {
        this.name = name;
        this.slug = slug;
        this.timezone = timezone;
        this.billingRef = billingRef;
        this.createdBy = createdBy;
    }

    public WorkspaceTracking tracking() {
        return new WorkspaceTracking(
                trackMarketingOpens,
                trackMarketingClicks,
                trackTransactionalOpens,
                trackTransactionalClicks);
    }

    /** The email link templates; {@code null} entries are defaults. */
    public EmailLinkTemplates links() {
        return new EmailLinkTemplates(
                linkOneClickUnsubscribeUrl,
                linkUnsubscribeUrl,
                linkOpenTrackingUrl,
                linkClickTrackingUrl,
                linkProviderFeedbackUrl);
    }

    /** Sets the template of a link; {@code null} restores the default. */
    public void setLink(EmailLink link, String template) {
        switch (link) {
            case ONE_CLICK_UNSUBSCRIBE -> linkOneClickUnsubscribeUrl = template;
            case UNSUBSCRIBE -> linkUnsubscribeUrl = template;
            case OPEN_TRACKING -> linkOpenTrackingUrl = template;
            case CLICK_TRACKING -> linkClickTrackingUrl = template;
            case PROVIDER_FEEDBACK -> linkProviderFeedbackUrl = template;
        }
    }
}
