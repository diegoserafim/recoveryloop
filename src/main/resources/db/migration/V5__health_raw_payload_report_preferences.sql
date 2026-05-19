create table health_raw_payload (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null,
    received_at timestamptz not null,
    source varchar(40) not null,
    raw_json text not null,
    processing_status varchar(40) not null,
    error_message text,
    created_at timestamptz not null default now(),
    constraint ck_health_raw_payload_source check (source in ('HEALTH_AUTO_EXPORT', 'APPLE_HEALTH', 'MANUAL')),
    constraint ck_health_raw_payload_status check (processing_status in ('RECEIVED', 'PROCESSED', 'FAILED', 'WARNING_NO_SAMPLES'))
);

create index ix_health_raw_payload_user_received on health_raw_payload (user_id, received_at desc);

create table user_report_preferences (
    user_id uuid primary key,
    report_style varchar(30) not null default 'BALANCED',
    tone varchar(30) not null default 'FRIENDLY',
    include_scores boolean not null default true,
    include_raw_numbers boolean not null default true,
    include_recommendations boolean not null default true,
    max_length varchar(30) not null default 'MEDIUM',
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint ck_user_report_preferences_style check (report_style in ('SIMPLE', 'BALANCED', 'ADVANCED')),
    constraint ck_user_report_preferences_tone check (tone in ('FRIENDLY', 'CLINICAL', 'MOTIVATIONAL')),
    constraint ck_user_report_preferences_length check (max_length in ('SHORT', 'MEDIUM', 'LONG'))
);
