alter table health_metric_samples
    add column batch_id uuid,
    add column raw_metadata_json text;

update health_metric_samples
set batch_id = (
    select b.id
    from health_data_batches b
    where b.tenant_id = health_metric_samples.tenant_id
      and b.patient_profile_id = health_metric_samples.patient_profile_id
    order by abs(extract(epoch from (b.received_at - health_metric_samples.start_time)))
    limit 1
)
where batch_id is null;

delete from health_metric_samples
where batch_id is null;

alter table health_metric_samples
    alter column batch_id set not null,
    add constraint fk_health_metric_samples_batch foreign key (batch_id) references health_data_batches (id);

create index ix_health_metric_samples_batch on health_metric_samples (batch_id);
create index ix_health_metric_samples_type_time on health_metric_samples (tenant_id, patient_profile_id, metric_type, start_time desc);
