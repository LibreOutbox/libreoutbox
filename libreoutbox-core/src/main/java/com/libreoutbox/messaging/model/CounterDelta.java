// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

import java.util.EnumMap;
import java.util.Map;

/** Increments of the counters of one key, accumulated during a transaction. Not thread-safe. */
public final class CounterDelta {
    private final Map<CounterMetric, Long> values = new EnumMap<>(CounterMetric.class);

    public void add(CounterMetric metric, long amount) {
        values.merge(metric, amount, Long::sum);
    }

    public long get(CounterMetric metric) {
        return values.getOrDefault(metric, 0L);
    }

    public boolean isEmpty() {
        return values.values().stream().allMatch(value -> value == 0);
    }
}
