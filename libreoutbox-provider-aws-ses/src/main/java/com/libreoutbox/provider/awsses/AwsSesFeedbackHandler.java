// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import static com.libreoutbox.provider.awsses.SnsSignatureVerifier.required;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FeedbackEvent;
import com.libreoutbox.provider.api.FeedbackHandler;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRejectedException.Reason;
import com.libreoutbox.provider.api.FeedbackRequest;
import java.util.List;
import java.util.Set;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.SdkException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class AwsSesFeedbackHandler implements FeedbackHandler {
    private static final JsonMapper JSON =
            JsonMapper.builder()
                    .enable(
                            DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                            DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .build();
    private static final Set<String> TYPES =
            Set.of("SubscriptionConfirmation", "Notification", "UnsubscribeConfirmation");
    private final SnsCertificates certificates;
    private final AwsClients clients;

    AwsSesFeedbackHandler(SnsCertificates certificates, AwsClients clients) {
        this.certificates = certificates;
        this.clients = clients;
    }

    @Override
    public List<FeedbackEvent> receive(EmailConnection connection, FeedbackRequest request)
            throws FeedbackRejectedException {
        return process(connection, request, true);
    }

    @Override
    public List<FeedbackEvent> parse(EmailConnection connection, FeedbackRequest request)
            throws FeedbackRejectedException {
        return process(connection, request, false);
    }

    private List<FeedbackEvent> process(
            EmailConnection connection, FeedbackRequest request, boolean network)
            throws FeedbackRejectedException {
        try {
            JsonNode envelope = JSON.readTree(request.body());

            if (envelope == null || !envelope.isObject()) {
                throw new FeedbackRejectedException(Reason.MALFORMED);
            }

            String type = required(envelope, "Type");

            if (!TYPES.contains(type)
                    || !envelope.hasNonNull("Signature")
                    || !"2".equals(required(envelope, "SignatureVersion"))
                    || !required(envelope, "TopicArn")
                            .equals(connection.text(AwsSesSettings.TOPIC))) {
                throw new FeedbackRejectedException(Reason.UNAUTHENTICATED);
            }

            SnsSignatureVerifier.verify(
                    envelope,
                    certificates.key(
                            connection.text(AwsSesSettings.REGION),
                            required(envelope, "SigningCertURL"),
                            network));

            if ("Notification".equals(type)) {
                return AwsSesEvents.parse(
                        connection,
                        JSON.readTree(required(envelope, "Message")),
                        required(envelope, "MessageId"));
            }

            if (network && "SubscriptionConfirmation".equals(type)) {
                clients.confirm(connection, required(envelope, "Token"));
            }

            return List.of();
        } catch (JacksonException exception) {
            throw new FeedbackRejectedException(Reason.MALFORMED);
        } catch (AwsServiceException exception) {
            throw new FeedbackRejectedException(confirmationFailure(exception));
        } catch (SdkException exception) {
            throw new FeedbackRejectedException(Reason.UNAVAILABLE);
        }
    }

    /** A permanent refusal (permissions, token, topic) is not retried as an outage. */
    private static Reason confirmationFailure(AwsServiceException exception) {
        int status = exception.statusCode();
        boolean temporary = status >= 500 || status == 429 || exception.isThrottlingException();

        return temporary ? Reason.UNAVAILABLE : Reason.UNAUTHENTICATED;
    }
}
