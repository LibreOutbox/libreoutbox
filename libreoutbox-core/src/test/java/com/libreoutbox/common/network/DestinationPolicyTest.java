// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.network;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.common.error.ApiException;
import java.net.InetAddress;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DestinationPolicyTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "127.0.0.1",
                "10.1.2.3",
                "172.16.0.1",
                "192.168.1.1",
                "169.254.169.254",
                "100.64.0.1",
                "0.0.0.1",
                "198.18.0.1",
                "::1",
                "fe80::1",
                "fd00::1",
                "fc00::1",
                "192.0.0.8",
                "192.0.2.10",
                "198.51.100.7",
                "203.0.113.5",
                "192.88.99.1",
                "255.255.255.255",
                "::10.0.0.1",
                "64:ff9b::7f00:1",
                "64:ff9b::a9fe:a9fe",
                "64:ff9b:1::a00:1",
                "2002:7f00:1::1",
                "2002:c0a8:101::1",
                "2001:db8::1",
                "2001:0:4136:e378:8000:63bf:3fff:fdd2"
            })
    void given_privateOrReservedAddress_when_checkedStrictly_then_notAllowed(String ip)
            throws Exception {
        // GIVEN
        DestinationPolicy policy = policy(false);

        // WHEN
        boolean allowed = policy.isAllowed(InetAddress.getByName(ip));

        // THEN
        assertThat(allowed).isFalse();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "93.184.216.34",
                "1.1.1.1",
                "2606:4700:4700::1111",
                "64:ff9b::101:101",
                "2002:101:101::1"
            })
    void given_publicAddress_when_checkedStrictly_then_allowed(String ip) throws Exception {
        // GIVEN
        DestinationPolicy policy = policy(false);

        // WHEN
        boolean allowed = policy.isAllowed(InetAddress.getByName(ip));

        // THEN
        assertThat(allowed).isTrue();
    }

    @Test
    void given_privateNetworksAllowed_when_checkingPrivateAddress_then_allowedButNotUnspecified()
            throws Exception {
        // GIVEN
        DestinationPolicy policy = policy(true);

        // WHEN
        boolean privateAddress = policy.isAllowed(InetAddress.getByName("10.0.0.5"));
        boolean unspecified = policy.isAllowed(InetAddress.getByName("0.0.0.0"));
        boolean multicast = policy.isAllowed(InetAddress.getByName("224.0.0.1"));

        // THEN
        assertThat(privateAddress).isTrue();
        assertThat(unspecified).isFalse();
        assertThat(multicast).isFalse();
    }

    @Test
    void given_loopbackHostName_when_resolvedStrictly_then_forbiddenDestinationFieldError() {
        // GIVEN
        DestinationPolicy policy = policy(false);

        // WHEN
        // THEN
        assertThatThrownBy(() -> policy.resolve("localhost", "smtp.host"))
                .isInstanceOf(ApiException.class)
                .satisfies(error ->
                        assertThat(((ApiException) error).fieldErrors().getFirst().code())
                                .isEqualTo("FORBIDDEN_DESTINATION"));
    }

    @Test
    void given_blankOrOverlongHost_when_resolved_then_invalid() {
        // GIVEN
        DestinationPolicy policy = policy(true);

        // WHEN
        // THEN
        assertThatThrownBy(() -> policy.resolve(" ", "host")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> policy.resolve("a".repeat(254), "host"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void given_unresolvableHost_when_resolved_then_unresolvable() {
        // GIVEN
        DestinationPolicy policy = policy(true);

        // WHEN
        // THEN
        assertThatThrownBy(() -> policy.resolve("does-not-exist.invalid", "host"))
                .satisfies(error ->
                        assertThat(((ApiException) error).fieldErrors().getFirst().code())
                                .isEqualTo("UNRESOLVABLE"));
    }

    @Test
    void given_literalPublicIp_when_resolved_then_returned() {
        // GIVEN
        DestinationPolicy policy = policy(false);

        // WHEN
        InetAddress address = policy.resolve("1.1.1.1", "host");

        // THEN
        assertThat(address.getHostAddress()).isEqualTo("1.1.1.1");
    }

    static DestinationPolicy policy(boolean allowPrivate) {
        return new DestinationPolicy(
                TestProperties.withNetwork(
                        new LibreOutboxProperties.Network(
                                allowPrivate, Duration.ofSeconds(1), Duration.ofSeconds(1))));
    }
}
