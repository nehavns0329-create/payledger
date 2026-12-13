CREATE TABLE outbox_events (
                               id UUID PRIMARY KEY,
                               aggregate_type VARCHAR(50) NOT NULL,
                               aggregate_id UUID NOT NULL,
                               event_type VARCHAR(50) NOT NULL,
                               payload TEXT NOT NULL,
                               status VARCHAR(20) NOT NULL,
                               created_at TIMESTAMPTZ NOT NULL,
                               published_at TIMESTAMPTZ,
                               CONSTRAINT uq_outbox_aggregate_event UNIQUE (aggregate_id, event_type)
);

CREATE INDEX idx_outbox_status_created ON outbox_events(status, created_at);