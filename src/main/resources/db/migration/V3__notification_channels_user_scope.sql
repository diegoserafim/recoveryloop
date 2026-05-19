alter table notification_channels
    add column user_account_id uuid,
    add column updated_at timestamptz not null default now();

alter table notification_channels
    alter column patient_profile_id drop not null,
    add constraint fk_notification_channels_user_account
        foreign key (user_account_id) references user_accounts (id),
    add constraint ck_notification_channels_target_present
        check (patient_profile_id is not null or user_account_id is not null);

create index ix_notification_channels_user
    on notification_channels (tenant_id, user_account_id);

create index ix_notification_channels_type_enabled
    on notification_channels (tenant_id, type, enabled);
