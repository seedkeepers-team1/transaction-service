CREATE TABLE purchase_order (
    order_id     UUID PRIMARY KEY,
    member_id    VARCHAR(255)  NOT NULL,
    lot_id       BIGINT        NOT NULL CHECK (lot_id > 0),
    packets      INTEGER       NOT NULL CHECK (packets > 0),
    growing_plan VARCHAR(1000) NOT NULL CHECK (length(trim(growing_plan)) > 0),
    status       VARCHAR(20)   NOT NULL CHECK (status IN ('PENDING', 'CONFIRMED', 'REJECTED')),
    failure_code VARCHAR(50),
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE INDEX purchase_order_member ON purchase_order (member_id, created_at DESC);