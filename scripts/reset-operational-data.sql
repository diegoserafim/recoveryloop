begin;

truncate table
    ai_run_logs,
    daily_reports,
    daily_checkins,
    health_metric_samples,
    health_data_batches,
    health_raw_payload
restart identity;

commit;
