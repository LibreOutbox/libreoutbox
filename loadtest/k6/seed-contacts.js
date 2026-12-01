// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors
//
// Seeds COUNT contacts through POST /api/v1/contacts (there is no bulk import endpoint), tagged
// with attributes.cohort = COHORT so a campaign audience can select exactly them. Re-running with
// the same COHORT and OFFSET answers 409 for existing addresses, which is counted as done.
//
//   COUNT=100000 COHORT=c100k VUS=32

import exec from "k6/execution";
import { check } from "k6";
import { bootstrap, client } from "./lib/libreoutbox.js";

const COUNT = Number(__ENV.COUNT || 10000);
const COHORT = __ENV.COHORT || "c10k";
const OFFSET = Number(__ENV.OFFSET || 0);

export const options = {
  setupTimeout: "120s",
  discardResponseBodies: true,
  scenarios: {
    seed: {
      executor: "shared-iterations",
      vus: Number(__ENV.VUS || 32),
      iterations: COUNT,
      maxDuration: __ENV.MAX_DURATION || "60m",
    },
  },
  summaryTrendStats: ["avg", "med", "p(95)", "p(99)", "max"],
};

export function setup() {
  return bootstrap();
}

export default function (context) {
  const index = OFFSET + exec.scenario.iterationInTest;
  const response = client(context.apiKey).post(
    "/api/v1/contacts",
    {
      email: `${COHORT}-${index}@loadtest.example`,
      subscribed: true,
      attributes: { firstName: `Ada ${index}`, cohort: COHORT, plan: index % 3 === 0 ? "pro" : "free" },
    },
    { name: "contact" },
  );
  check(response, { "contact created": (r) => r.status === 201 || r.status === 409 });
}
