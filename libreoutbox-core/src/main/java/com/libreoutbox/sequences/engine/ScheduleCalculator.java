// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;
import org.springframework.scheduling.support.CronExpression;

/**
 * Fire times of {@code SCHEDULE} triggers: six-field Spring cron expressions ({@code sec min hour
 * day month weekday}) evaluated in the trigger's time zone. Schedules may not fire more often than
 * every {@value #MIN_INTERVAL_MINUTES} minutes, which keeps a single sequence from enrolling a
 * whole audience over and over.
 */
public final class ScheduleCalculator {
    static final int MIN_INTERVAL_MINUTES = 15;

    private static final Duration MIN_INTERVAL = Duration.ofMinutes(MIN_INTERVAL_MINUTES);

    /** Consecutive fire times compared; enough to cover irregular expressions within a day. */
    private static final int SAMPLES = 100;

    private ScheduleCalculator() {}

    /** The first fire time strictly after {@code after}, or empty when it never fires again. */
    public static Optional<Instant> next(String cron, String timezone, Instant after) {
        ZonedDateTime next = CronExpression.parse(cron).next(after.atZone(ZoneId.of(timezone)));

        return Optional.ofNullable(next).map(ZonedDateTime::toInstant);
    }

    /**
     * Describes why the schedule is unusable, or returns {@code null} when it is valid: an invalid
     * expression or time zone, an expression that never fires, or fire times closer than the
     * minimum interval.
     */
    public static String problem(String cron, String timezone, Instant reference) {
        CronExpression expression;
        ZoneId zone;

        try {
            expression = CronExpression.parse(cron);
            zone = ZoneId.of(timezone);
        } catch (IllegalArgumentException | DateTimeException exception) {
            return "must be a valid six-field cron expression (sec min hour day month weekday)";
        }

        ZonedDateTime previous = expression.next(reference.atZone(zone));

        if (previous == null) {
            return "never fires";
        }

        for (int sample = 0; sample < SAMPLES; sample++) {
            ZonedDateTime next = expression.next(previous);

            if (next == null) {
                return null;
            }

            if (Duration.between(previous, next).compareTo(MIN_INTERVAL) < 0) {
                return "must not fire more often than every " + MIN_INTERVAL_MINUTES + " minutes";
            }

            previous = next;
        }

        return null;
    }
}
