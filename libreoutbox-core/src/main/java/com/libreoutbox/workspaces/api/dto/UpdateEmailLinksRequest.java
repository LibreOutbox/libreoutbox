// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.libreoutbox.common.links.EmailLink;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Partial update of the email link templates. A field that is omitted keeps its template; a field
 * sent as {@code null} or an empty string resets the link to its default.
 *
 * <p>A class with setters rather than a record: Jackson calls a setter for every field present in
 * the JSON, including explicit {@code null}s, so {@link #sent()} can tell "omitted" from "null",
 * which a record creator cannot.
 */
@Schema(
        description =
                "Changed email link templates. Omitted fields are unchanged; null or an empty"
                        + " string resets a link to its default (linkDefaults). Each template is an"
                        + " absolute https URL (http only for loopback hosts or when the instance"
                        + " allows private networks) of at most 500 printable ASCII characters,"
                        + " without user information or fragment, with {token} exactly once in the"
                        + " path or query. Unsubscribe URLs may contain one"
                        + " {contact.attributes.<key>} (a top-level contact attribute) instead of"
                        + " or next to {token}, for an opt-out page of your own application; the"
                        + " value must be a nonblank string of at most 256 characters, also after"
                        + " URL encoding. Without a usable value, a marketing email fails"
                        + " (UNSUBSCRIBE_ATTRIBUTE_INVALID) and a transactional email is sent"
                        + " omitting any unresolved links. Both unsubscribe URLs also accept"
                        + " one {message.id} in the path or query. It is the message's UUID and"
                        + " only identifies the email; it never authorizes an opt-out. Click"
                        + " tracking also"
                        + " needs {index} exactly once. No"
                        + " other {...} placeholders. Field error codes: LENGTH, INVALID,"
                        + " INSECURE_URL, PLACEHOLDER_MISSING, PLACEHOLDER_DUPLICATE,"
                        + " PLACEHOLDER_UNKNOWN, PLACEHOLDER_IN_HOST.")
public class UpdateEmailLinksRequest {
    private final Map<EmailLink, @Nullable String> sent = new EnumMap<>(EmailLink.class);

    /** The fields present in the request; a {@code null} value means "reset". */
    @JsonIgnore
    public Map<EmailLink, @Nullable String> sent() {
        return Collections.unmodifiableMap(sent);
    }

    @Schema(
            maxLength = 500,
            example = "https://links.example.com/one-click-unsubscribe?token={token}",
            description =
                    "List-Unsubscribe one-click (POST) URL with {token}, one"
                            + " {contact.attributes.<key>} or both, optionally with {message.id}")
    public @Size(max = 500) @Nullable String getOneClickUnsubscribeUrl() {
        return sent.get(EmailLink.ONE_CLICK_UNSUBSCRIBE);
    }

    public void setOneClickUnsubscribeUrl(@Nullable String template) {
        sent.put(EmailLink.ONE_CLICK_UNSUBSCRIBE, template);
    }

    @Schema(
            maxLength = 500,
            example = "https://links.example.com/unsubscribe?token={token}",
            description =
                    "Unsubscribe link of the email body ({{unsubscribeUrl}}) with {token}, one"
                            + " {contact.attributes.<key>} or both, optionally with {message.id}"
                            + "; unset, it uses oneClickUnsubscribeUrl when that is set")
    public @Size(max = 500) @Nullable String getUnsubscribeUrl() {
        return sent.get(EmailLink.UNSUBSCRIBE);
    }

    public void setUnsubscribeUrl(@Nullable String template) {
        sent.put(EmailLink.UNSUBSCRIBE, template);
    }

    @Schema(
            maxLength = 500,
            example = "https://links.example.com/o/{token}",
            description = "Open tracking pixel URL with {token}")
    public @Size(max = 500) @Nullable String getOpenTrackingUrl() {
        return sent.get(EmailLink.OPEN_TRACKING);
    }

    public void setOpenTrackingUrl(@Nullable String template) {
        sent.put(EmailLink.OPEN_TRACKING, template);
    }

    @Schema(
            maxLength = 500,
            example = "https://links.example.com/c/{token}/{index}",
            description = "Click redirect URL with {token} and {index}")
    public @Size(max = 500) @Nullable String getClickTrackingUrl() {
        return sent.get(EmailLink.CLICK_TRACKING);
    }

    public void setClickTrackingUrl(@Nullable String template) {
        sent.put(EmailLink.CLICK_TRACKING, template);
    }

    @Schema(
            maxLength = 500,
            example = "https://links.example.com/provider-feedback/{token}",
            description =
                    "Provider delivery feedback webhook URL with {token}, shown when a webhook"
                            + " provider (such as Brevo or Resend) is set up or its URL rotated")
    public @Size(max = 500) @Nullable String getProviderFeedbackUrl() {
        return sent.get(EmailLink.PROVIDER_FEEDBACK);
    }

    public void setProviderFeedbackUrl(@Nullable String template) {
        sent.put(EmailLink.PROVIDER_FEEDBACK, template);
    }
}
