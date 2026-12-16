// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import static com.libreoutbox.provider.awsses.AwsSesProviderTest.CONNECTION;
import static com.libreoutbox.provider.awsses.AwsSesProviderTest.REGION;
import static com.libreoutbox.provider.awsses.SnsSamples.URL;
import static com.libreoutbox.provider.awsses.SnsSamples.event;
import static com.libreoutbox.provider.awsses.SnsSamples.request;
import static com.libreoutbox.provider.awsses.SnsSamples.signed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.libreoutbox.provider.api.BounceType;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRejectedException.Reason;
import com.libreoutbox.provider.api.FeedbackRequest;
import com.libreoutbox.provider.api.FeedbackType;
import com.libreoutbox.provider.api.OutboundDestinations;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import software.amazon.awssdk.services.sns.model.SnsException;

class AwsSesFeedbackTest {
    private final AwsClients clients = mock(AwsClients.class);
    private final SnsCertificates certificates = mock(SnsCertificates.class);
    private final AwsSesFeedbackHandler handler = new AwsSesFeedbackHandler(certificates, clients);

    @BeforeEach
    void certificate() throws Exception {
        when(certificates.key(eq(REGION), eq(URL), anyBoolean()))
                .thenReturn(SnsSamples.publicKey());
    }

    @ParameterizedTest
    @CsvSource({
        "Delivery,delivery,DELIVERED",
        "DeliveryDelay,deliveryDelay,DEFERRED",
        "Complaint,complaint,COMPLAINED",
        "Bounce,bounce,BOUNCED",
        "Click,click,CLICKED",
        "Open,open,OPENED",
        "Reject,reject,REJECTED"
    })
    void given_signedMessage_when_receive_then_correlatesRedeliveries(
            String name, String field, FeedbackType type) throws Exception {
        // GIVEN
        var input = request(signed("Notification", event(name, field).toString()));

        // WHEN
        var events = handler.receive(CONNECTION, input);

        // THEN
        assertThat(handler.parse(CONNECTION, input)).isEqualTo(events);
        var first = events.getFirst();
        assertThat(first.type()).isEqualTo(type);
        assertThat(first.eventId()).isEqualTo("sns-id");
        assertThat(first.reference()).isEqualTo("reference");
        assertThat(first.providerMessageId()).isEqualTo("ses-id");
        if (type == FeedbackType.CLICKED) {
            assertThat(first.url()).isEqualTo("https://example.org/news");
        }
        if (type == FeedbackType.BOUNCED) {
            assertThat(first.bounceType()).isEqualTo(BounceType.HARD);
        }
    }

    @ParameterizedTest
    @CsvSource({
        "Open,open,Mozilla/5.0 (via ggpht.com GoogleImageProxy),false",
        "Open,open,Mozilla/5.0,true",
        "Open,open,Thunderbird/128.0,false",
        "Open,open,,false",
        "Click,click,GoogleImageProxy,false"
    })
    void given_snsUserAgent_when_receive_then_flagsOnlyPrefetchOpens(
            String name, String field, String userAgent, boolean automated) throws Exception {
        // GIVEN
        var payload = event(name, field);
        if (userAgent != null) {
            payload.withObject("/" + field).put("userAgent", userAgent);
        }
        var input = request(signed("Notification", payload.toString()));

        // WHEN
        var feedback = handler.receive(CONNECTION, input).getFirst();

        // THEN
        assertThat(feedback.automated()).isEqualTo(automated);
    }

    @Test
    void given_signedConfirmation_when_receive_then_confirmsOnlySubscription() throws Exception {
        // GIVEN
        var subscribe = request(signed("SubscriptionConfirmation", "confirm"));
        var unsubscribe = request(signed("UnsubscribeConfirmation", "removed"));

        // WHEN
        assertThat(handler.receive(CONNECTION, unsubscribe)).isEmpty();
        verify(clients, never()).confirm(CONNECTION, "token");
        var results = handler.receive(CONNECTION, subscribe);

        // THEN
        verify(clients).confirm(CONNECTION, "token");
        assertThat(results).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"403,UNAUTHENTICATED", "404,UNAUTHENTICATED", "429,UNAVAILABLE", "500,UNAVAILABLE"})
    void given_awsRefusesConfirmation_when_receive_then_onlyOutagesAreRetried(
            int status, Reason reason) throws Exception {
        // GIVEN
        var subscribe = request(signed("SubscriptionConfirmation", "confirm"));
        doThrow(SnsException.builder().statusCode(status).build())
                .when(clients)
                .confirm(CONNECTION, "token");

        // WHEN
        // THEN
        assertThatThrownBy(() -> handler.receive(CONNECTION, subscribe))
                .isInstanceOfSatisfying(
                        FeedbackRejectedException.class,
                        rejected -> assertThat(rejected.reason()).isEqualTo(reason));
    }

    @Test
    void given_notSpamReport_when_parse_then_noComplaint() throws Exception {
        // GIVEN
        var event = event("Complaint", "complaint");
        event.withObject("/complaint").put("complaintFeedbackType", "not-spam");

        // WHEN
        var events = AwsSesEvents.parse(CONNECTION, event, "id");

        // THEN
        assertThat(events).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "SignatureVersion,1",
        "Signature,invalid",
        "Message,tampered",
        "TopicArn,wrong",
        "Type,unknown",
        "Token,changed"
    })
    void given_untrustedEnvelope_when_receive_then_deniesBeforeConfirmation(
            String field, String value) throws Exception {
        // GIVEN
        var bad = request(signed("SubscriptionConfirmation", "confirm").put(field, value));

        // WHEN
        // THEN
        assertThatThrownBy(() -> handler.receive(CONNECTION, bad))
                .isInstanceOf(FeedbackRejectedException.class);
        verifyNoInteractions(clients);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Transient", "Undetermined"})
    void given_nonPermanentBounce_when_parse_then_countsAsSoft(String bounce) throws Exception {
        // GIVEN
        var event = event("Bounce", "bounce");
        event.withObject("/bounce").put("bounceType", bounce);

        // WHEN
        var first = AwsSesEvents.parse(CONNECTION, event, "id").getFirst();

        // THEN
        assertThat(first.bounceType()).isEqualTo(BounceType.SOFT);
    }

    @Test
    void given_unrelatedOrInvalidEvent_when_parse_then_noEffect() throws Exception {
        // GIVEN
        var other = event("Send", "send");
        var invalid = event("Click", "click");
        invalid.withObject("/mail/tags").putArray("ses:configuration-set").add("other");

        // WHEN
        // THEN
        assertThat(AwsSesEvents.parse(CONNECTION, other, "id")).isEmpty();
        assertThatThrownBy(() -> AwsSesEvents.parse(CONNECTION, invalid, "id"))
                .isInstanceOf(FeedbackRejectedException.class);
        assertThatThrownBy(() ->
                        handler.receive(CONNECTION, new FeedbackRequest(Map.of(), new byte[] {1})))
                .isInstanceOf(FeedbackRejectedException.class);
    }

    /**
     * Verifying and parsing 1,000 signed redeliveries with a cached public key took 333 ms in a
     * Java 25 Docker test run with JaCoCo. This excludes HTTP and database persistence.
     */
    @Test
    void given_signedBurst_when_receive_then_stableEventIdentity() throws Exception {
        // GIVEN
        var input = request(signed("Notification", event("Open", "open").toString()));

        // WHEN
        var first = handler.receive(CONNECTION, input);

        // THEN
        for (int i = 1; i < 1000; i++) {
            assertThat(handler.receive(CONNECTION, input)).isEqualTo(first);
        }
    }

    @ParameterizedTest
    @CsvSource({
        "302,0,UNAVAILABLE",
        "503,0,UNAVAILABLE",
        "200,16385,UNAUTHENTICATED",
        "200,10,UNAUTHENTICATED"
    })
    void given_badCertificateResponse_when_fetch_then_rejectsAndCloses(
            int status, int size, Reason expected) throws Exception {
        // GIVEN
        var policy = mock(OutboundDestinations.class);
        var resolver = spy(new SnsCertificates(policy, new AwsSesProviderProperties(4, 1, 1)));
        var connection = mock(HttpsURLConnection.class);
        doReturn(connection).when(resolver).open(URI.create(URL));
        when(connection.getResponseCode()).thenReturn(status);
        when(connection.getInputStream()).thenReturn(new ByteArrayInputStream(new byte[size]));

        // WHEN
        // THEN
        assertThatThrownBy(() -> resolver.key(REGION, URL, true))
                .isInstanceOfSatisfying(
                        FeedbackRejectedException.class,
                        error -> assertThat(error.reason()).isEqualTo(expected));
        verify(policy).requireAllowed("sns.eu-central-1.amazonaws.com");
        verify(connection).setInstanceFollowRedirects(false);
        verify(connection).disconnect();
    }

    @Test
    void given_validEncoding_when_decode_then_readsX509() throws Exception {
        // GIVEN
        TrustManagerFactory factory =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        var sample = ((X509TrustManager) factory.getTrustManagers()[0]).getAcceptedIssuers()[0];

        // WHEN
        var certificate = SnsCertificates.decode(sample.getEncoded());

        // THEN
        assertThat(certificate).isEqualTo(sample);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "[]",
                "{}",
                "null",
                "{\"Type\":\"Notification\",\"Type\":\"SubscriptionConfirmation\"}"
            })
    void given_invalidEnvelope_when_receive_then_rejectsBeforeFetchingCertificate(String body) {
        // GIVEN
        var request = new FeedbackRequest(Map.of(), body.getBytes(StandardCharsets.UTF_8));

        // WHEN
        // THEN
        assertThatThrownBy(() -> handler.receive(CONNECTION, request))
                .isInstanceOf(FeedbackRejectedException.class);
        verifyNoInteractions(clients);
    }

    @Test
    void given_regionalCertificate_when_verify_then_checksOriginAndCaches() throws Exception {
        // GIVEN
        var policy = mock(OutboundDestinations.class);
        var resolver = spy(new SnsCertificates(policy, new AwsSesProviderProperties(4, 1, 1)));
        var certificate = mock(X509Certificate.class);
        when(certificate.getPublicKey()).thenReturn(SnsSamples.publicKey());
        doReturn(certificate).when(resolver).download(URL);

        // WHEN
        var key = resolver.key(REGION, URL, true);

        // THEN
        assertThat(resolver.key(REGION, URL, false)).isEqualTo(key);
        assertThat(resolver.key(REGION, URL, true)).isEqualTo(key);
        verify(resolver).download(URL);
        assertThatThrownBy(() -> resolver.key("us-east-1", URL, true))
                .isInstanceOf(FeedbackRejectedException.class);
        assertThatThrownBy(() -> resolver.key(REGION, URL + "?query", true))
                .isInstanceOf(FeedbackRejectedException.class);
        verifyNoInteractions(policy);
    }
}
