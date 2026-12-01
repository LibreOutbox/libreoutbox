// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.api.dto.MessagePreviewLinkResponse;
import com.libreoutbox.messaging.api.dto.MessagePreviewResponse;
import com.libreoutbox.messaging.engine.LinkExtractor;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.policy.OneTimeLinkPolicy;
import com.libreoutbox.messaging.repository.MessageRepository;
import com.libreoutbox.templates.model.RenderedEmail;
import com.libreoutbox.templates.service.TemplateRenderingService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Previews a sent message: renders its pinned, immutable template revision again with its stored
 * render data and its contact's current attributes, through the sandboxed renderer service, exactly
 * like the delivery worker but without tracking. No tracking or unsubscribe token is created (the
 * unsubscribe link is inert), links keep their original destinations, no open pixel is added and no
 * event is recorded. Content is never logged.
 *
 * <p>Render data is kept for sent messages until {@code libreoutbox.delivery.content-retention}
 * clears it; afterwards, after the contact was erased or the template deleted, the preview fails
 * with {@code MESSAGE_CONTENT_EXPIRED} (410).
 */
@Service
public class MessagePreviewService {
    /** The unsubscribe link of previews: an inert fragment that carries no token. */
    static final String PREVIEW_UNSUBSCRIBE_URL = "#unsubscribe-preview";

    /** Links listed per preview, like the tracked links stored per message. */
    static final int MAX_LINKS = 250;

    private final MessageRepository messages;
    private final ContactService contacts;
    private final MessageContentBuilder contentBuilder;
    private final TemplateRenderingService rendering;
    private final TransactionTemplate readOnly;

    public MessagePreviewService(
            MessageRepository messages,
            ContactService contacts,
            MessageContentBuilder contentBuilder,
            TemplateRenderingService rendering,
            PlatformTransactionManager transactionManager) {
        this.messages = messages;
        this.contacts = contacts;
        this.contentBuilder = contentBuilder;
        this.rendering = rendering;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
    }

    /** What is rendered: loaded in a short read-only transaction, rendered outside of it. */
    private record Source(Message message, Map<String, Object> variables) {}

    /**
     * The message's subject, HTML, text and original links.
     *
     * @throws ApiException {@code NOT_FOUND} for a message of another workspace or none, {@code
     *     MESSAGE_CONTENT_EXPIRED} when the content can no longer be rendered, {@code
     *     SERVICE_UNAVAILABLE} when the renderer is unavailable
     */
    public MessagePreviewResponse preview(UUID workspaceId, UUID messageId) {
        Source source = readOnly.execute(status -> load(workspaceId, messageId));
        Message message = source.message();
        RenderedEmail email;

        try {
            email =
                    rendering.renderRevision(
                            workspaceId, message.getTemplateRevisionId(), source.variables());
        } catch (ApiException exception) {
            if (exception.code() == ErrorCode.PRECONDITION_FAILED) {
                throw expired("The message's template revision was deleted.");
            }

            throw exception;
        }

        return new MessagePreviewResponse(
                message.getId(),
                message.getTemplateKey(),
                message.getTemplateRevisionId(),
                email.subject(),
                email.html(),
                email.text(),
                links(email.html()));
    }

    private Source load(UUID workspaceId, UUID messageId) {
        Message message =
                messages.findByIdAndWorkspaceId(messageId, workspaceId)
                        .orElseThrow(() -> ApiException.notFound("Message"));

        if (message.getRenderData() == null || message.getTemplateRevisionId() == null) {
            throw expired(
                    "The message's render data is not stored: it was cleared by the content"
                            + " retention or erasure, or the message was never sent.");
        }

        ContactSnapshot contact =
                message.getContactId() == null
                        ? null
                        : contacts.find(workspaceId, message.getContactId()).orElse(null);

        if (contact == null) {
            throw expired("The message's contact was erased.");
        }

        return new Source(
                message, contentBuilder.variables(message, contact, PREVIEW_UNSUBSCRIBE_URL));
    }

    private static List<MessagePreviewLinkResponse> links(String html) {
        return LinkExtractor.links(html, MAX_LINKS).stream()
                .map(url ->
                        new MessagePreviewLinkResponse(url, OneTimeLinkPolicy.looksOneTime(url)))
                .toList();
    }

    private static ApiException expired(String message) {
        return new ApiException(ErrorCode.MESSAGE_CONTENT_EXPIRED, message);
    }
}
