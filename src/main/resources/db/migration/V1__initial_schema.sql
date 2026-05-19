create extension if not exists pgcrypto;

create table tenants (
    id uuid primary key default gen_random_uuid(),
    name varchar(160) not null,
    slug varchar(80) not null,
    status varchar(30) not null,
    created_at timestamptz not null default now(),
    constraint uk_tenants_slug unique (slug),
    constraint ck_tenants_status check (status in ('ACTIVE', 'INACTIVE', 'SUSPENDED'))
);

create table user_accounts (
    id uuid primary key default gen_random_uuid(),
    tenant_id uuid not null,
    email varchar(320) not null,
    name varchar(160) not null,
    role varchar(30) not null,
    created_at timestamptz not null default now(),
    constraint fk_user_accounts_tenant foreign key (tenant_id) references tenants (id),
    constraint uk_user_accounts_tenant_email unique (tenant_id, email),
    constraint ck_user_accounts_role check (role in ('OWNER', 'ADMIN', 'CLINICIAN', 'PATIENT', 'VIEWER'))
);

create table patient_profiles (
    id uuid primary key default gen_random_uuid(),
    tenant_id uuid not null,
    user_account_id uuid,
    display_name varchar(160) not null,
    birth_year integer,
    sex varchar(30),
    notes text,
    created_at timestamptz not null default now(),
    constraint fk_patient_profiles_tenant foreign key (tenant_id) references tenants (id),
    constraint fk_patient_profiles_user_account foreign key (user_account_id) references user_accounts (id),
    constraint ck_patient_profiles_birth_year check (birth_year is null or (birth_year >= 1900 and birth_year <= 2100)),
    constraint ck_patient_profiles_sex check (sex is null or sex in ('FEMALE', 'MALE', 'OTHER', 'UNKNOWN'))
);

create table health_data_batches (
    id uuid primary key default gen_random_uuid(),
    tenant_id uuid not null,
    patient_profile_id uuid not null,
    source varchar(40) not null,
    external_batch_id varchar(160),
    payload_json text not null,
    received_at timestamptz not null,
    constraint fk_health_data_batches_tenant foreign key (tenant_id) references tenants (id),
    constraint fk_health_data_batches_patient_profile foreign key (patient_profile_id) references patient_profiles (id),
    constraint ck_health_data_batches_source check (source in ('HEALTH_AUTO_EXPORT', 'APPLE_HEALTH', 'MANUAL'))
);

create table health_metric_samples (
    id uuid primary key default gen_random_uuid(),
    tenant_id uuid not null,
    patient_profile_id uuid not null,
    metric_type varchar(80) not null,
    value_numeric numeric(18, 6),
    value_text text,
    unit varchar(40),
    start_time timestamptz not null,
    end_time timestamptz,
    source varchar(40) not null,
    created_at timestamptz not null default now(),
    constraint fk_health_metric_samples_tenant foreign key (tenant_id) references tenants (id),
    constraint fk_health_metric_samples_patient_profile foreign key (patient_profile_id) references patient_profiles (id),
    constraint ck_health_metric_samples_source check (source in ('HEALTH_AUTO_EXPORT', 'APPLE_HEALTH', 'MANUAL')),
    constraint ck_health_metric_samples_value_present check (value_numeric is not null or value_text is not null),
    constraint ck_health_metric_samples_time_range check (end_time is null or end_time >= start_time)
);

create table daily_checkins (
    id uuid primary key default gen_random_uuid(),
    tenant_id uuid not null,
    patient_profile_id uuid not null,
    checkin_date date not null,
    pain_level integer not null,
    fatigue_level integer not null,
    bowel_status varchar(80),
    urine_night_events integer,
    paresthesia_level integer not null,
    mood varchar(80),
    notes text,
    created_at timestamptz not null default now(),
    constraint fk_daily_checkins_tenant foreign key (tenant_id) references tenants (id),
    constraint fk_daily_checkins_patient_profile foreign key (patient_profile_id) references patient_profiles (id),
    constraint uk_daily_checkins_patient_date unique (tenant_id, patient_profile_id, checkin_date),
    constraint ck_daily_checkins_pain_level check (pain_level between 0 and 10),
    constraint ck_daily_checkins_fatigue_level check (fatigue_level between 0 and 10),
    constraint ck_daily_checkins_paresthesia_level check (paresthesia_level between 0 and 10),
    constraint ck_daily_checkins_urine_night_events check (urine_night_events is null or urine_night_events >= 0)
);

create table daily_reports (
    id uuid primary key default gen_random_uuid(),
    tenant_id uuid not null,
    patient_profile_id uuid not null,
    report_date date not null,
    summary_json text not null,
    ai_report_text text,
    status varchar(30) not null,
    created_at timestamptz not null default now(),
    constraint fk_daily_reports_tenant foreign key (tenant_id) references tenants (id),
    constraint fk_daily_reports_patient_profile foreign key (patient_profile_id) references patient_profiles (id),
    constraint uk_daily_reports_patient_date unique (tenant_id, patient_profile_id, report_date),
    constraint ck_daily_reports_status check (status in ('PENDING', 'GENERATING', 'READY', 'FAILED', 'SENT'))
);

create table notification_channels (
    id uuid primary key default gen_random_uuid(),
    tenant_id uuid not null,
    patient_profile_id uuid not null,
    type varchar(30) not null,
    destination varchar(320) not null,
    enabled boolean not null default true,
    created_at timestamptz not null default now(),
    constraint fk_notification_channels_tenant foreign key (tenant_id) references tenants (id),
    constraint fk_notification_channels_patient_profile foreign key (patient_profile_id) references patient_profiles (id),
    constraint ck_notification_channels_type check (type in ('TELEGRAM', 'WHATSAPP', 'PUSH', 'EMAIL'))
);

create table ai_run_logs (
    id uuid primary key default gen_random_uuid(),
    tenant_id uuid not null,
    patient_profile_id uuid not null,
    provider varchar(80) not null,
    model varchar(120) not null,
    input_tokens integer,
    output_tokens integer,
    cost_estimate numeric(12, 6),
    status varchar(30) not null,
    created_at timestamptz not null default now(),
    constraint fk_ai_run_logs_tenant foreign key (tenant_id) references tenants (id),
    constraint fk_ai_run_logs_patient_profile foreign key (patient_profile_id) references patient_profiles (id),
    constraint ck_ai_run_logs_tokens check (
        (input_tokens is null or input_tokens >= 0)
        and (output_tokens is null or output_tokens >= 0)
    ),
    constraint ck_ai_run_logs_cost_estimate check (cost_estimate is null or cost_estimate >= 0),
    constraint ck_ai_run_logs_status check (status in ('STARTED', 'SUCCEEDED', 'FAILED'))
);

create index ix_user_accounts_tenant_id on user_accounts (tenant_id);
create index ix_patient_profiles_tenant_id on patient_profiles (tenant_id);
create index ix_health_data_batches_patient on health_data_batches (tenant_id, patient_profile_id, received_at desc);
create index ix_health_data_batches_external_id on health_data_batches (tenant_id, external_batch_id);
create index ix_health_metric_samples_patient_time on health_metric_samples (tenant_id, patient_profile_id, start_time desc);
create index ix_daily_checkins_patient_date on daily_checkins (tenant_id, patient_profile_id, checkin_date desc);
create index ix_daily_reports_patient_date on daily_reports (tenant_id, patient_profile_id, report_date desc);
create index ix_notification_channels_patient on notification_channels (tenant_id, patient_profile_id);
create index ix_ai_run_logs_patient_created_at on ai_run_logs (tenant_id, patient_profile_id, created_at desc);
