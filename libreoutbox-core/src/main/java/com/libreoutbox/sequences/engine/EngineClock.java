// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import java.time.Clock;
import java.util.Calendar;
import java.util.Date;
import java.util.TimeZone;

/**
 * Lets the engine read time from LibreOutbox's {@link Clock}, so timer due dates, job locks and the
 * read model's {@code wakeAt} all come from one source (and tests can move time for both). The
 * engine never sets the time: LibreOutbox's clock is read-only.
 */
final class EngineClock implements org.flowable.common.engine.impl.runtime.Clock {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    private final Clock clock;

    EngineClock(Clock clock) {
        this.clock = clock;
    }

    @Override
    public Date getCurrentTime() {
        return Date.from(clock.instant());
    }

    @Override
    public Calendar getCurrentCalendar() {
        return getCurrentCalendar(UTC);
    }

    @Override
    public Calendar getCurrentCalendar(TimeZone timeZone) {
        Calendar calendar = Calendar.getInstance(timeZone);
        calendar.setTime(getCurrentTime());

        return calendar;
    }

    @Override
    public TimeZone getCurrentTimeZone() {
        return UTC;
    }

    @Override
    public void setCurrentTime(Date currentTime) {
        throw new UnsupportedOperationException("The engine clock follows LibreOutbox's clock");
    }

    @Override
    public void setCurrentCalendar(Calendar currentTime) {
        throw new UnsupportedOperationException("The engine clock follows LibreOutbox's clock");
    }

    @Override
    public void reset() {
        // Nothing to reset: the time always comes from LibreOutbox's clock.
    }
}
