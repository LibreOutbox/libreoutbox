-- Load-test report, run by run.sh after a scenario (read-only except for nothing: it only selects).
-- Variables: :'since' (run start, timestamptz), :'start_lsn' (WAL position at start), :'started'
-- (epoch seconds at start).
\pset footer off
\pset null '-'

\echo '== Messages accepted since the run started, by status'
select status, count(*) from libreoutbox.messages where created_at >= :'since' group by status order by 2 desc;

\echo '== Send throughput (messages with sent_at since the run started)'
with sent as (
    select sent_at, created_at from libreoutbox.messages
    where created_at >= :'since' and sent_at is not null
)
select count(*) as sent,
       min(sent_at) as first_sent,
       max(sent_at) as last_sent,
       round(count(*) / greatest(extract(epoch from max(sent_at) - min(sent_at)), 1)::numeric, 1)
           as avg_sent_per_s
from sent;

\echo '== Sent per 10 s window (peak and steady state)'
select to_timestamp(floor(extract(epoch from sent_at) / 10) * 10) as window_start,
       count(*) as sent,
       round(count(*) / 10.0, 1) as per_s
from libreoutbox.messages
where created_at >= :'since' and sent_at is not null
group by 1 order by 1;

\echo '== Accepted per 10 s window'
select to_timestamp(floor(extract(epoch from created_at) / 10) * 10) as window_start,
       count(*) as accepted,
       round(count(*) / 10.0, 1) as per_s
from libreoutbox.messages
where created_at >= :'since'
group by 1 order by 1;

\echo '== End-to-end latency accepted -> sent (seconds)'
select round(percentile_cont(0.50) within group (order by extract(epoch from sent_at - created_at))::numeric, 3) as p50,
       round(percentile_cont(0.90) within group (order by extract(epoch from sent_at - created_at))::numeric, 3) as p90,
       round(percentile_cont(0.99) within group (order by extract(epoch from sent_at - created_at))::numeric, 3) as p99,
       round(max(extract(epoch from sent_at - created_at))::numeric, 3) as max
from libreoutbox.messages
where created_at >= :'since' and sent_at is not null;

\echo '== Error codes'
select error_code, count(*) from libreoutbox.messages
where created_at >= :'since' and error_code is not null group by 1 order by 2 desc limit 10;

\echo '== Campaigns started since the run started'
select name, status, captured_recipients, started_at, completed_at,
       round(extract(epoch from completed_at - started_at)::numeric, 1) as seconds
from libreoutbox.campaigns where created_at >= :'since';

\echo '== Sequence runs started since the run started, by status'
select status, count(*) from libreoutbox.sequence_runs where started_at >= :'since' group by 1;

\echo '== Database: transactions, rows and WAL during the run'
select xact_commit, xact_rollback, tup_inserted, tup_updated, tup_deleted, deadlocks,
       round(xact_commit / greatest(extract(epoch from now()) - :started, 1)::numeric, 1) as commits_per_s
from pg_stat_database where datname = current_database();
select pg_size_pretty(pg_wal_lsn_diff(pg_current_wal_lsn(), :'start_lsn')) as wal_written,
       pg_size_pretty((pg_wal_lsn_diff(pg_current_wal_lsn(), :'start_lsn')
           / greatest(extract(epoch from now()) - :started, 1))::bigint) || '/s' as wal_rate;

\echo '== Top statements by total execution time'
select round(total_exec_time::numeric, 0) as total_ms,
       calls,
       round(mean_exec_time::numeric, 3) as mean_ms,
       rows,
       left(regexp_replace(query, '\s+', ' ', 'g'), 160) as query
from pg_stat_statements
order by total_exec_time desc limit 25;

\echo '== Top statements by calls'
select calls, round(total_exec_time::numeric, 0) as total_ms,
       left(regexp_replace(query, '\s+', ' ', 'g'), 160) as query
from pg_stat_statements
order by calls desc limit 25;

\echo '== Table activity (writes and dead tuples)'
select schemaname || '.' || relname as table, n_tup_ins, n_tup_upd, n_tup_hot_upd, n_tup_del, n_dead_tup
from pg_stat_user_tables
where n_tup_ins + n_tup_upd + n_tup_del > 0
order by n_tup_ins + n_tup_upd + n_tup_del desc limit 20;
