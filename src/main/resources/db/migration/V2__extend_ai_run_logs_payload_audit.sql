alter table ai_run_logs
    add column request_summary_json text,
    add column request_prompt text,
    add column response_text text,
    add column error_message text,
    add column started_at timestamptz,
    add column completed_at timestamptz;

update ai_run_logs
set started_at = created_at
where started_at is null;
