// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.provider;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.network.DestinationPolicy;
import com.libreoutbox.provider.api.OutboundDestinations;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Offers the {@link DestinationPolicy} to provider modules through the provider SPI. */
@Component
@RequiredArgsConstructor
public class PolicyOutboundDestinations implements OutboundDestinations {
    private static final String UNRESOLVABLE = "UNRESOLVABLE";

    private final DestinationPolicy policy;

    @Override
    public void requireAllowed(String host) throws DestinationRejectedException {
        try {
            policy.resolve(host, "host");
        } catch (ApiException exception) {
            boolean unresolvable =
                    exception.fieldErrors().stream()
                            .anyMatch(error -> UNRESOLVABLE.equals(error.code()));

            throw new DestinationRejectedException(unresolvable);
        }
    }
}
