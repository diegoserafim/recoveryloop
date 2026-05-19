alter table health_metric_samples
    add column sample_hash varchar(64);

update health_metric_samples
set sample_hash = encode(digest(
    patient_profile_id::text || '|' ||
    metric_type || '|' ||
    source || '|' ||
    start_time::text || '|' ||
    coalesce(end_time::text, '') || '|' ||
    coalesce(value_numeric::text, '') || '|' ||
    coalesce(unit, ''),
    'sha256'), 'hex')
where sample_hash is null;

delete from health_metric_samples a
using health_metric_samples b
where a.ctid < b.ctid
  and a.sample_hash = b.sample_hash;

alter table health_metric_samples
    alter column sample_hash set not null;

create unique index uk_health_metric_samples_sample_hash on health_metric_samples (sample_hash);
