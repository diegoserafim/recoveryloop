alter table health_raw_payload
    add column date_range_detected text;

alter table health_data_batches
    add column raw_payload_id uuid;

alter table health_data_batches
    add constraint fk_health_data_batches_raw_payload foreign key (raw_payload_id) references health_raw_payload (id);

create index ix_health_data_batches_raw_payload on health_data_batches (raw_payload_id);
