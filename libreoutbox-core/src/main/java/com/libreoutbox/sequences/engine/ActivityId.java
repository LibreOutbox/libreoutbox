// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

/**
 * The BPMN element ids the compiler gives a step's elements: {@code step_<key>} for the step itself
 * and {@code step_<key>.<part>} for the elements belonging to it. Step keys match {@code
 * [a-z0-9][a-z0-9_-]*}, so the prefix makes every id a valid XML name and the dot, which keys never
 * contain, separates the part without ambiguity.
 *
 * @param stepKey the sequence step key
 * @param part the element of the step
 */
public record ActivityId(String stepKey, Part part) {
    static final String PREFIX = "step_";

    /** The elements of a step that the engine executes or waits in. */
    public enum Part {
        /** The step's service task: enters and executes the step. */
        STEP(""),
        /** DELAY: the timer. */
        TIMER(".timer"),
        /** DELAY: the service task after the timer fired. */
        ELAPSED(".elapsed"),
        /** WAIT_FOR_EVENT: the receive task the event triggers. */
        WAIT(".wait"),
        /** WAIT_FOR_EVENT: the service task after the event arrived. */
        RECEIVED(".received"),
        /** WAIT_FOR_EVENT: the timeout timer on the receive task. */
        TIMEOUT(".timeout"),
        /**
         * WAIT_FOR_EVENT: the service task after the timeout in versions published before stored
         * events were re-checked at the timeout; always continues with {@code timedOut}.
         */
        TIMED_OUT(".timedOut"),
        /**
         * WAIT_FOR_EVENT: the service task after the timeout. Re-checks the run's stored events
         * once, then routes by outcome ({@code received} or {@code timedOut}).
         */
        LAPSED(".lapsed"),
        /** WEBHOOK: the external worker task that calls the endpoint. */
        CALL(".call"),
        /** WEBHOOK: the timer before a retry. */
        RETRY(".retry"),
        /** The exclusive gateway choosing the branch by outcome. */
        ROUTE(".route");

        private final String suffix;

        Part(String suffix) {
            this.suffix = suffix;
        }
    }

    /** The element id of a part of a step. */
    public static String of(String stepKey, Part part) {
        return PREFIX + stepKey + part.suffix;
    }

    /** Parses an element id written by {@link #of}. */
    public static ActivityId parse(String activityId) {
        if (activityId == null || !activityId.startsWith(PREFIX)) {
            throw new IllegalArgumentException("Not a sequence step element: " + activityId);
        }

        String rest = activityId.substring(PREFIX.length());
        int dot = rest.indexOf('.');

        if (dot < 0) {
            return new ActivityId(rest, Part.STEP);
        }

        String suffix = rest.substring(dot);

        for (Part part : Part.values()) {
            if (part.suffix.equals(suffix)) {
                return new ActivityId(rest.substring(0, dot), part);
            }
        }

        throw new IllegalArgumentException("Unknown sequence step element: " + activityId);
    }
}
