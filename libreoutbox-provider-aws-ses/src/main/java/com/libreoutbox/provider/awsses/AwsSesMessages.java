// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.OutboundEmail;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeUtility;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import software.amazon.awssdk.services.sesv2.model.Body;
import software.amazon.awssdk.services.sesv2.model.Content;
import software.amazon.awssdk.services.sesv2.model.MessageHeader;
import software.amazon.awssdk.services.sesv2.model.MessageTag;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;

final class AwsSesMessages {
    static final String REFERENCE = "libreoutbox-message-id";

    private AwsSesMessages() {}

    static SendEmailRequest request(EmailConnection connection, OutboundEmail email) {
        Body.Builder body = Body.builder().html(content(html(email)));

        if (email.text() != null) {
            body.text(content(email.text()));
        }

        var headers =
                email.headers().entrySet().stream()
                        .filter(entry -> !OutboundEmail.MESSAGE_ID.equalsIgnoreCase(entry.getKey()))
                        .map(entry ->
                                MessageHeader.builder()
                                        .name(entry.getKey())
                                        .value(entry.getValue())
                                        .build())
                        .toList();

        var request =
                SendEmailRequest.builder()
                        .fromEmailAddress(sender(email))
                        .destination(destination -> destination.toAddresses(email.to()))
                        .content(content ->
                                content.simple(message ->
                                        message.subject(content(email.subject()))
                                                .body(body.build())
                                                .headers(headers)))
                        .configurationSetName(connection.text(AwsSesSettings.SET))
                        .emailTags(
                                MessageTag.builder()
                                        .name(REFERENCE)
                                        .value(email.reference())
                                        .build())
                        .configurationOverrides(overrides ->
                                overrides.tracking(tracking ->
                                        tracking.openTrackingEnabled(
                                                        email.trackOpens() ? "ENABLED" : "DISABLED")
                                                .clickTrackingEnabled(
                                                        email.trackClicks()
                                                                ? "ENABLED"
                                                                : "DISABLED")))
                        .overrideConfiguration(config ->
                                config.credentialsProvider(AwsClients.credentials(connection)));

        if (email.replyTo() != null) {
            request.replyToAddresses(email.replyTo());
        }

        return request.build();
    }

    private static String sender(OutboundEmail email) {
        if (email.fromName() == null) {
            return email.fromEmail();
        }

        try {
            return MimeUtility.unfold(
                    new InternetAddress(
                                    email.fromEmail(),
                                    email.fromName(),
                                    StandardCharsets.UTF_8.name())
                            .toString());
        } catch (UnsupportedEncodingException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Content content(String data) {
        return Content.builder().data(data).charset(StandardCharsets.UTF_8.name()).build();
    }

    private static String html(OutboundEmail email) {
        if (!email.trackClicks()) {
            return email.html();
        }

        String html = email.html();
        Document document = Parser.htmlParser().setTrackPosition(true).parseInput(html, "");
        // Repaired markup can contain several elements for one original start tag.
        var positions = new TreeSet<Integer>();

        for (Element link : document.select("a[href]:not([ses:no-track])")) {
            var range = link.sourceRange();
            if (range.isTracked() && email.internalLink().test(link.attr("href").trim())) {
                positions.add(range.start().pos() + 2); // Immediately after <a or <A.
            }
        }

        if (positions.isEmpty()) {
            return html;
        }

        StringBuilder result = new StringBuilder(html.length());
        int previous = 0;

        for (int position : positions) {
            result.append(html, previous, position).append(" ses:no-track");
            previous = position;
        }

        return result.append(html, previous, html.length()).toString();
    }
}
