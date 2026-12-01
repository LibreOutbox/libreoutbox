#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (C) 2026 The LibreOutbox Authors
#
# Runs one k6 scenario against the running load-test stack and writes everything to
# loadtest/results/<run id>/: k6 output and summary, container CPU/memory samples, queue and
# database samples (every 5 s), and report.txt (throughput, latency, PostgreSQL statistics).
#
#   loadtest/scripts/run.sh <scenario> [ENV=value ...]
#   loadtest/scripts/run.sh transactional RATE=1000 DURATION=60s
#
# Statement statistics and database counters are reset at the start of each run.
set -euo pipefail

cd "$(dirname "$0")/.."
scenario="$1"
shift
run_id="${RUN_ID:-$(date +%Y%m%d-%H%M%S)-${scenario}}"
out="results/${run_id}"
mkdir -p "${out}"
compose=(docker compose -f compose.yaml)
psql=("${compose[@]}" exec -T postgres psql -U libreoutbox -d libreoutbox -X -q)

k6_env=(-e "RUN_ID=${run_id}")
for assignment in "$@"; do
    k6_env+=(-e "${assignment}")
done

"${psql[@]}" -c "create extension if not exists pg_stat_statements" > /dev/null
"${psql[@]}" -c "select pg_stat_statements_reset()" -c "select pg_stat_reset()" > /dev/null
since=$("${psql[@]}" -Atc "select now()")
start_lsn=$("${psql[@]}" -Atc "select pg_current_wal_lsn()")
started=$(date +%s)
echo "run ${run_id} since ${since}" | tee "${out}/run.txt"
printf '%s\n' "$@" >> "${out}/run.txt"
"${compose[@]}" ps --format '{{.Name}}' >> "${out}/run.txt"

sample() {
    while true; do
        docker stats --no-stream --format '{{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}' \
            | grep libreoutbox-loadtest | sed "s/^/$(date +%H:%M:%S)\t/" >> "${out}/docker-stats.tsv" || true
        "${psql[@]}" -At -F $'\t' -c "
            select to_char(now(), 'HH24:MI:SS'),
                   (select count(*) from libreoutbox.delivery_queue),
                   (select count(*) from libreoutbox.delivery_queue where claim_token is not null),
                   (select coalesce(round(extract(epoch from now() - min(available_at))), 0)
                      from libreoutbox.delivery_queue where claim_token is null and available_at <= now()),
                   (select count(*) from flowable.act_ru_job),
                   (select count(*) from flowable.act_ru_timer_job),
                   (select count(*) from libreoutbox.feedback_inbox),
                   (select count(*) from pg_stat_activity where state = 'active'),
                   (select count(*) from pg_stat_activity where wait_event_type = 'Lock'),
                   (select string_agg(w, ',') from (select wait_event_type || ':' || wait_event || '=' || count(*) as w
                      from pg_stat_activity where wait_event is not null and state = 'active'
                      group by wait_event_type, wait_event order by count(*) desc limit 4) t)" \
            >> "${out}/db-samples.tsv" 2> /dev/null || true
        sleep 5
    done
}
printf 'time\tqueue\tclaimed\toldest_due_s\tflowable_jobs\tflowable_timers\tfeedback_inbox\tactive\tlock_waits\twaits\n' \
    > "${out}/db-samples.tsv"
sample &
sampler=$!
trap 'kill ${sampler} 2> /dev/null || true' EXIT

"${compose[@]}" run --rm "${k6_env[@]}" k6 run --quiet \
    --summary-export "/results/${run_id}/k6-summary.json" "${scenario}.js" 2>&1 \
    | grep -v "^ *Container " | tee "${out}/k6.txt" || true

# Wait until the queue, the sequence engine (jobs and timers) and campaigns are idle (or DRAIN_TIMEOUT seconds passed).
deadline=$(( $(date +%s) + ${DRAIN_TIMEOUT:-900} ))
while [ "$(date +%s)" -lt "${deadline}" ]; do
    pending=$("${psql[@]}" -Atc "select (select count(*) from libreoutbox.delivery_queue)
        + (select count(*) from flowable.act_ru_job)
        + (select count(*) from flowable.act_ru_timer_job)
        + (select count(*) from libreoutbox.feedback_inbox)
        + (select count(*) from libreoutbox.campaigns where status in ('SENDING', 'SCHEDULED'))")
    [ "${pending}" = "0" ] && break
    sleep 5
done
sleep 6

"${psql[@]}" -v since="${since}" -v start_lsn="${start_lsn}" -v started="${started}" \
    -f /dev/stdin < scripts/report.sql > "${out}/report.txt" 2>&1
awk -F'\t' '{ split($3, c, "%"); cpu[$2] += c[1]; n[$2]++; if (c[1] > max[$2]) max[$2] = c[1] }
    END { for (k in cpu) printf "%-40s avg CPU %6.1f%%  max %6.1f%%\n", k, cpu[k] / n[k], max[k] }' \
    "${out}/docker-stats.tsv" | sort > "${out}/cpu.txt" || true
cat "${out}/cpu.txt" >> "${out}/report.txt"
echo "Report: ${out}/report.txt"
