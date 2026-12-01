// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.network;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.error.ApiException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Server-side request forgery (SSRF) protection for connections to user-configured hosts (SMTP
 * servers, webhooks). A destination is resolved once and rejected when any of its addresses is
 * loopback, link-local (including cloud metadata endpoints such as 169.254.169.254),
 * site-local/private, unique local IPv6, multicast, unspecified or reserved for special use
 * (documentation, benchmarking, carrier-grade NAT), unless the operator allows private networks.
 * IPv6 addresses that carry an IPv4 address (IPv4-compatible, NAT64 and 6to4) are judged by that
 * IPv4 address; Teredo addresses are never public. Callers must connect to the returned address,
 * not re-resolve the host name, to prevent DNS rebinding.
 */
@Component
public class DestinationPolicy {
    private final boolean allowPrivateNetworks;

    public DestinationPolicy(LibreOutboxProperties properties) {
        this.allowPrivateNetworks = properties.network().allowPrivateNetworks();
    }

    /**
     * Resolves and checks a host; throws a validation error naming the field when it is not
     * allowed.
     */
    public InetAddress resolve(String host, String field) {
        if (host == null || host.isBlank() || host.length() > 253) {
            throw ApiException.invalidField(field, "INVALID", "must be a valid host name");
        }

        InetAddress[] addresses;

        try {
            addresses = InetAddress.getAllByName(host.trim().toLowerCase(Locale.ROOT));
        } catch (UnknownHostException exception) {
            throw ApiException.invalidField(field, "UNRESOLVABLE", "could not be resolved");
        }

        for (InetAddress address : addresses) {
            if (!isAllowed(address)) {
                throw ApiException.invalidField(
                        field,
                        "FORBIDDEN_DESTINATION",
                        "points to a private or reserved network address");
            }
        }

        return addresses[0];
    }

    public boolean isAllowed(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isMulticastAddress()) {
            return false;
        }

        return allowPrivateNetworks || isPublic(address);
    }

    /** Whether the address is a public internet address, regardless of the operator setting. */
    public static boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return false;
        }

        byte[] bytes = address.getAddress();

        return address instanceof Inet6Address ? isPublicIpv6(bytes) : isPublicIpv4(bytes);
    }

    private static boolean isPublicIpv6(byte[] bytes) {
        int first = bytes[0] & 0xFF;
        int second = bytes[1] & 0xFF;
        int third = bytes[2] & 0xFF;
        int fourth = bytes[3] & 0xFF;

        // fc00::/7 unique local, 2001:db8::/32 documentation, 2001::/32 Teredo.
        boolean uniqueLocal = (first & 0xFE) == 0xFC;
        boolean documentation = first == 0x20 && second == 0x01 && third == 0x0D && fourth == 0xB8;
        boolean teredo = first == 0x20 && second == 0x01 && third == 0 && fourth == 0;

        if (uniqueLocal || documentation || teredo) {
            return false;
        }

        return embeddedIpv4(bytes).map(DestinationPolicy::isPublicIpv4).orElse(true);
    }

    /**
     * The IPv4 address inside an IPv4-compatible (::a.b.c.d), NAT64 (64:ff9b::/96, 64:ff9b:1::/48)
     * or 6to4 (2002::/16) address.
     */
    private static Optional<byte[]> embeddedIpv4(byte[] bytes) {
        boolean leadingZeros = Arrays.equals(bytes, 0, 12, new byte[12], 0, 12);
        boolean nat64 =
                (bytes[0] & 0xFF) == 0x00
                        && (bytes[1] & 0xFF) == 0x64
                        && (bytes[2] & 0xFF) == 0xFF
                        && (bytes[3] & 0xFF) == 0x9B;

        if (leadingZeros || nat64) {
            return Optional.of(Arrays.copyOfRange(bytes, 12, 16));
        }

        if ((bytes[0] & 0xFF) == 0x20 && (bytes[1] & 0xFF) == 0x02) {
            return Optional.of(Arrays.copyOfRange(bytes, 2, 6));
        }

        return Optional.empty();
    }

    private static boolean isPublicIpv4(byte[] bytes) {
        int first = bytes[0] & 0xFF;
        int second = bytes[1] & 0xFF;
        int third = bytes[2] & 0xFF;

        // 0.0.0.0/8 this network, 10/8, 127/8, 169.254/16, 172.16/12, 192.168/16 (also when they
        // arrive embedded in an IPv6 address), 100.64.0.0/10 carrier-grade NAT, 192.0.0.0/24 IETF
        // protocol assignments, 192.0.2.0/24, 198.51.100.0/24 and 203.0.113.0/24 documentation,
        // 192.88.99.0/24 6to4 relay, 198.18.0.0/15 benchmarking, 224.0.0.0/3 multicast and
        // reserved.
        boolean thisNetwork = first == 0;
        boolean privateOrLocal =
                first == 10
                        || first == 127
                        || (first == 169 && second == 254)
                        || (first == 172 && second >= 16 && second <= 31)
                        || (first == 192 && second == 168);
        boolean carrierGradeNat = first == 100 && second >= 64 && second <= 127;
        boolean special =
                (first == 192 && second == 0 && (third == 0 || third == 2))
                        || (first == 192 && second == 88 && third == 99)
                        || (first == 198 && second == 51 && third == 100)
                        || (first == 203 && second == 0 && third == 113);
        boolean benchmarking = first == 198 && (second == 18 || second == 19);

        return !thisNetwork
                && !privateOrLocal
                && !carrierGradeNat
                && !special
                && !benchmarking
                && first < 224;
    }
}
