// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.campaigns.api.dto.CampaignTestResultResponse;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.directory.WorkspaceDirectory.WorkspaceInfo;
import com.libreoutbox.common.directory.WorkspaceTracking;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.links.EmailLinkDefaults;
import com.libreoutbox.common.links.EmailLinkTemplates;
import com.libreoutbox.common.links.EmailLinks;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.providers.service.ProviderResolver;
import com.libreoutbox.spi.usage.UsageGate;
import com.libreoutbox.spi.usage.UsageLimitExceededException;
import com.libreoutbox.templates.model.RenderedEmail;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.service.TemplateRenderingService;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CampaignTestSenderTest {
    private final TemplateRenderingService templates = mock(TemplateRenderingService.class);
    private final ProviderResolver providers = mock(ProviderResolver.class);
    private final UsageGate usage = mock(UsageGate.class);
    private final WorkspaceDirectory workspaces = mock(WorkspaceDirectory.class);
    private final Campaign campaign = CampaignSenderTest.sendingCampaign();
    private final UUID revision = UUID.randomUUID();
    private CampaignTestSender sender;

    @BeforeEach
    void setUp() {
        EmailLinks links =
                new EmailLinks(
                        workspaces,
                        new EmailLinkDefaults(TestProperties.defaults()),
                        Clock.systemUTC());
        sender = new CampaignTestSender(templates, providers, usage, workspaces, links);
        when(workspaces.find(any())).thenReturn(Optional.empty());
        when(templates.renderRevision(eq(campaign.getWorkspaceId()), eq(revision), anyMap()))
                .thenReturn(
                        new RenderedEmail(
                                UUID.randomUUID(),
                                revision,
                                1,
                                TemplateCategory.MARKETING,
                                "News",
                                "<p>Hi</p>",
                                null));
        EmailConnection provider =
                new EmailConnection(
                        UUID.randomUUID(),
                        campaign.getWorkspaceId(),
                        "CONSOLE",
                        "hello@example.com",
                        null,
                        null,
                        Map.of(),
                        Map.of());
        when(providers.resolve(campaign.getWorkspaceId(), null)).thenReturn(provider);
        when(providers.sendNow(any(), any())).thenReturn(SendResult.accepted("<id@x>"));
    }

    @Test
    void given_workingProvider_when_send_then_sentWithTestPrefix() throws Exception {
        // GIVEN
        // WHEN
        CampaignTestResultResponse result = sender.send(campaign, revision, "me@example.com");

        // THEN
        assertThat(result.status()).isEqualTo("SENT");
        verify(providers).sendNow(any(), argThat(email -> email.subject().equals("[Test] News")));
    }

    @Test
    void given_workspaceUnsubscribeTemplate_when_send_then_rendersItsInertPreviewLink() {
        // GIVEN
        when(workspaces.find(campaign.getWorkspaceId()))
                .thenReturn(
                        Optional.of(
                                new WorkspaceInfo(
                                        campaign.getWorkspaceId(),
                                        "Acme",
                                        "UTC",
                                        null,
                                        WorkspaceTracking.DEFAULTS,
                                        new EmailLinkTemplates(
                                                null,
                                                "https://links.example.com/u?t={token}",
                                                null,
                                                null,
                                                null))));

        // WHEN
        sender.send(campaign, revision, "me@example.com");

        // THEN
        verify(templates)
                .renderRevision(
                        eq(campaign.getWorkspaceId()),
                        eq(revision),
                        argThat(variables ->
                                "https://links.example.com/u?t=preview"
                                        .equals(variables.get("unsubscribeUrl"))));
    }

    @Test
    void given_noTemplate_when_send_then_rendersTheDefaultInertPreviewLink() {
        // GIVEN
        // WHEN
        sender.send(campaign, revision, "me@example.com");

        // THEN
        verify(templates)
                .renderRevision(
                        eq(campaign.getWorkspaceId()),
                        eq(revision),
                        argThat(variables ->
                                "http://localhost:3000/api/u/preview"
                                        .equals(variables.get("unsubscribeUrl"))));
    }

    @Test
    void given_providerFailure_when_send_then_failedWithStableCode() throws Exception {
        // GIVEN
        when(providers.sendNow(any(), any()))
                .thenReturn(SendResult.failed(SendFailure.permanent("SMTP_REJECTED", "Rejected.")));

        // WHEN
        CampaignTestResultResponse result = sender.send(campaign, revision, "me@example.com");

        // THEN
        assertThat(result.status()).isEqualTo("FAILED");
        assertThat(result.errorCode()).isEqualTo("SMTP_REJECTED");
    }

    @Test
    void given_exhaustedAllowance_when_send_then_failedWithoutSending() throws Exception {
        // GIVEN
        doThrow(new UsageLimitExceededException("limit"))
                .when(usage)
                .consume(any(), any(), anyLong(), anyString());

        // WHEN
        CampaignTestResultResponse result = sender.send(campaign, revision, "me@example.com");

        // THEN
        assertThat(result.errorCode()).isEqualTo("USAGE_LIMIT_REACHED");
        verify(providers, never()).sendNow(any(), any());
    }

    @Test
    void given_renderFailure_when_send_then_failedWithErrorCode() throws Exception {
        // GIVEN
        when(templates.renderRevision(eq(campaign.getWorkspaceId()), eq(revision), anyMap()))
                .thenThrow(ApiException.invalid("too large"));

        // WHEN
        CampaignTestResultResponse result = sender.send(campaign, revision, "me@example.com");

        // THEN
        assertThat(result.errorCode()).isEqualTo("VALIDATION_FAILED");
        verify(providers, never()).sendNow(any(), any());
    }
}
