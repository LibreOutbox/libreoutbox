// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import com.libreoutbox.common.scheduling.PeriodicJob;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The {@link PeriodicJob} beans by name; names must be unique. */
class PeriodicJobs {
    private final Map<String, PeriodicJob> byName;

    PeriodicJobs(List<PeriodicJob> jobs) {
        this.byName =
                jobs.stream()
                        .collect(
                                Collectors.toUnmodifiableMap(
                                        PeriodicJob::name, Function.identity()));
    }

    Optional<PeriodicJob> find(String name) {
        return Optional.ofNullable(byName.get(name));
    }

    Collection<PeriodicJob> all() {
        return byName.values();
    }
}
