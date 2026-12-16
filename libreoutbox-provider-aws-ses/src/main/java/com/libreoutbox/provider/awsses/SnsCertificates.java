// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRejectedException.Reason;
import com.libreoutbox.provider.api.OutboundDestinations;
import com.libreoutbox.provider.api.OutboundDestinations.DestinationRejectedException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.concurrent.CompletionException;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

/** Only public AWS certificates are shared. TLS authenticates the fixed regional SNS origin. */
final class SnsCertificates {
    private static final Pattern FILE =
            Pattern.compile("SimpleNotificationService-[a-zA-Z0-9]{32,64}\\.pem");
    private static final int LIMIT = 16384;
    private final Cache<String, X509Certificate> cache =
            Caffeine.newBuilder().maximumSize(128).expireAfterWrite(Duration.ofHours(1)).build();
    private final OutboundDestinations destinations;
    private final AwsSesProviderProperties properties;

    SnsCertificates(OutboundDestinations destinations, AwsSesProviderProperties properties) {
        this.destinations = destinations;
        this.properties = properties;
    }

    PublicKey key(String region, String url, boolean allowFetch) throws FeedbackRejectedException {
        String prefix = "https://sns." + region + ".amazonaws.com/";

        if (!url.startsWith(prefix) || !FILE.matcher(url.substring(prefix.length())).matches()) {
            throw new FeedbackRejectedException(Reason.UNAUTHENTICATED);
        }

        try {
            X509Certificate certificate =
                    allowFetch ? cache.get(url, this::download) : cache.getIfPresent(url);

            if (certificate == null) {
                throw new FeedbackRejectedException(Reason.UNAVAILABLE);
            }

            certificate.checkValidity();
            return certificate.getPublicKey();
        } catch (CompletionException exception) {
            Throwable cause = exception.getCause();
            boolean temporary =
                    cause instanceof IOException
                            || (cause instanceof DestinationRejectedException rejection
                                    && rejection.unresolvable());

            throw new FeedbackRejectedException(
                    temporary ? Reason.UNAVAILABLE : Reason.UNAUTHENTICATED);
        } catch (GeneralSecurityException exception) {
            cache.invalidate(url);
            throw new FeedbackRejectedException(Reason.UNAUTHENTICATED);
        }
    }

    X509Certificate download(String url) {
        URI uri = URI.create(url);

        try {
            destinations.requireAllowed(uri.getHost());
            HttpsURLConnection connection = open(uri);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(properties.connectTimeoutSeconds() * 1000);
            connection.setReadTimeout(properties.requestTimeoutSeconds() * 1000);
            try {
                if (connection.getResponseCode() != 200) {
                    throw new IOException("SNS certificate unavailable");
                }
                try (var stream = connection.getInputStream()) {
                    return decode(stream.readNBytes(LIMIT + 1));
                }
            } finally {
                connection.disconnect();
            }
        } catch (IOException | GeneralSecurityException | DestinationRejectedException exception) {
            throw new CompletionException(exception);
        }
    }

    HttpsURLConnection open(URI uri) throws IOException {
        return (HttpsURLConnection) uri.toURL().openConnection();
    }

    static X509Certificate decode(byte[] bytes) throws GeneralSecurityException {
        if (bytes.length > LIMIT) {
            throw new GeneralSecurityException("Certificate size exceeded");
        }

        return (X509Certificate)
                CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(bytes));
    }
}
