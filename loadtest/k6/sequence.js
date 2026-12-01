// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors
//
// Scenario 3: heavy sequence enrolment. Publishes (once) a sequence triggered by the event
// lt.signup with SEND_EMAIL -> DELAY -> SEND_EMAIL, then posts COUNT events for new contacts at
// RATE per second (each event creates its contact and enrols it). run.sh waits until the engine
// has no jobs left; the DELAY timers fire DELAY later (default PT1M), so set DRAIN_TIMEOUT above it.
//
//   COUNT=50000 RATE=500 DELAY=PT1M

import exec from "k6/execution";
import { fail } from "k6";
import { bootstrap, client, expectStatus, orderData } from "./lib/libreoutbox.js";

const COUNT = Number(__ENV.COUNT || 10000);
const RATE = Number(__ENV.RATE || 300);
const RUN = __ENV.RUN_ID || `${Date.now()}`;
const REENTRY = __ENV.REENTRY || "ONCE";
const KEY = __ENV.SEQUENCE_KEY || `lt-journey-${REENTRY.toLowerCase().replace("_", "-")}`;

export const options = {
  setupTimeout: "120s",
  discardResponseBodies: true,
  scenarios: {
    events: {
      executor: "constant-arrival-rate",
      rate: RATE,
      timeUnit: "1s",
      duration: `${Math.ceil(COUNT / RATE)}s`,
      preAllocatedVUs: Math.max(50, RATE / 5),
      maxVUs: Math.max(200, RATE),
    },
  },
  summaryTrendStats: ["avg", "med", "p(90)", "p(95)", "p(99)", "max"],
};

function ensureSequence(api) {
  const page = api.get("/api/v1/sequences?size=100").json();
  const existing = page.items.find((sequence) => sequence.key === KEY);

  if (existing && existing.status === "ACTIVE") {
    return existing.id;
  }

  const definition = {
    trigger: { type: "EVENT", event: "lt.signup" },
    start: "first",
    reentry: REENTRY,
    steps: {
      first: { type: "SEND_EMAIL", template: "lt-order-shipped", next: "wait" },
      wait: { type: "DELAY", duration: __ENV.DELAY || "PT1M", next: "second" },
      second: { type: "SEND_EMAIL", template: "lt-order-shipped", next: "end" },
      end: { type: "EXIT", reason: "done" },
    },
  };
  let id = existing && existing.id;

  if (!id) {
    const created = api.post("/api/v1/sequences", { key: KEY, name: "Load test journey", definition });

    if (created.status !== 201) {
      fail(`sequence: HTTP ${created.status} ${created.body}`);
    }

    id = created.json().id;
  }

  const published = api.post(`/api/v1/sequences/${id}/publish`, {});

  if (published.status !== 200) {
    fail(`publish: HTTP ${published.status} ${published.body}`);
  }

  return id;
}

export function setup() {
  const context = bootstrap();
  context.sequenceId = ensureSequence(client(context.apiKey));

  return context;
}

export default function (context) {
  const index = exec.scenario.iterationInTest;

  if (index >= COUNT) {
    return;
  }

  const response = client(context.apiKey).post(
    "/api/v1/events",
    {
      name: "lt.signup",
      eventId: `${RUN}-${index}`,
      contact: { email: `wf-${RUN}-${index}@loadtest.example` },
      data: orderData(index),
    },
    { name: "event" },
  );
  expectStatus(response, 202, "event");
}
