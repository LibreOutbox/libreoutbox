# LibreOutbox load tests

A Docker Compose stack with k6 scenarios to measure end-to-end throughput; test values only, not a production example.

```sh
loadtest/scripts/build.sh && docker compose -f loadtest/compose.yaml up -d
loadtest/scripts/run.sh transactional RATE=800 DURATION=90s   # also: seed-contacts, campaign, sequence, feedback
docker compose -f loadtest/compose.yaml down -v
```

Each run writes its k6 output and a database report to `loadtest/results/<run id>/`.
