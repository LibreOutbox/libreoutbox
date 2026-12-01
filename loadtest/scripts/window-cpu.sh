#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (C) 2026 The LibreOutbox Authors
#
# Average CPU per container between two times (HH:MM:SS, as in docker-stats.tsv), e.g. only while
# a campaign was being delivered:  loadtest/scripts/window-cpu.sh results/<run> 10:44:35 10:45:55
set -euo pipefail
awk -F'\t' -v from="$2" -v to="$3" '$1 >= from && $1 <= to {
    split($3, c, "%"); cpu[$2] += c[1]; n[$2]++ }
    END { for (k in cpu) printf "%-40s %6.1f%%\n", k, cpu[k] / n[k] }' "$1/docker-stats.tsv" | sort
