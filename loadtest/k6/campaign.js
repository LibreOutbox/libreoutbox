// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors
//
// Scenario 2: a marketing campaign to every contact of COHORT (seed them first with
// seed-contacts.js). Creates an audience, estimates it, creates the campaign with PACE sends per
// minute and launches it; run.sh then waits until the campaign completed and the queue is empty.
//
//   COHORT=c100k PACE=600000

import { fail } from "k6";
import { bootstrap, client } from "./lib/libreoutbox.js";

const COHORT = __ENV.COHORT || "c10k";
const PACE = Number(__ENV.PACE || 600000);
const RUN = __ENV.RUN_ID || `${Date.now()}`;

export const options = { setupTimeout: "120s", iterations: 1, vus: 1 };

export function setup() {
  return bootstrap();
}

function body(response, status, what) {
  if (response.status !== status) {
    fail(`${what}: HTTP ${response.status} ${response.body}`);
  }

  return response.json();
}

export default function (context) {
  const api = client(context.apiKey);
  const definition = { path: "contact.attributes.cohort", op: "eq", value: COHORT };
  const key = `lt-${RUN}-${Date.now()}`.toLowerCase().replace(/[^a-z0-9-]/g, "-").slice(-60);
  const audience = body(
    api.post("/api/v1/audiences", { key, name: `Load test ${COHORT}`, definition }),
    201,
    "audience",
  );
  const estimate = body(api.post("/api/v1/audiences/estimate", { definition }), 200, "estimate");
  const campaign = body(
    api.post("/api/v1/campaigns", {
      name: `Load test ${RUN}`,
      templateId: context.marketingTemplateId,
      audienceId: audience.id,
      maxSendsPerMinute: PACE,
    }),
    201,
    "campaign",
  );
  const launched = api.post(`/api/v1/campaigns/${campaign.id}/launch`, {
    expectedRecipients: estimate.eligible,
  });
  console.log(`campaign ${campaign.id}: ${estimate.eligible} recipients, launch HTTP ${launched.status}`);
}
