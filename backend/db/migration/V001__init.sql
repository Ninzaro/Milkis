-- Flyway Migration V001__init.sql
-- SaajhaKhata Core Schema
-- References: docs/design.md (K2, K6, K7, K8, K9, K10, K11, K16, K17, K18, K19, K21, K22, §6, §7, §8, §10, §11, §14, §15, §23)

-- 1. App User & Tenancy
CREATE TABLE app_user (
    id UUID PRIMARY KEY,
    phone TEXT NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE tenant (
    id UUID PRIMARY KEY,
    name TEXT NOT NULL,
    vertical TEXT NOT NULL DEFAULT 'milk',
    sync_rev BIGINT NOT NULL DEFAULT 0,
    helper_can_cash BOOLEAN NOT NULL DEFAULT TRUE,
    status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'TOMBSTONE', 'PURGED')),
    tombstone_until TIMESTAMPTZ,
    purged_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_tenant_tombstone ON tenant (status, tombstone_until);

CREATE TABLE membership (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    user_id UUID REFERENCES app_user(id),
    phone TEXT NOT NULL,
    role TEXT NOT NULL CHECK (role IN ('OWNER', 'HELPER', 'HOUSEHOLD')),
    status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'REVOKED')),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_membership_tenant_phone_role UNIQUE (tenant_id, phone, role)
);
CREATE INDEX idx_membership_user_id ON membership(user_id);
CREATE INDEX idx_membership_phone ON membership(phone);

-- 2. Debtors (Households / Walk-in Parties)
-- Invariant (§6): NO phone column on debtor table! primary_membership_id is the phone source.
CREATE TABLE debtor (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    primary_membership_id UUID NOT NULL REFERENCES membership(id),
    name TEXT NOT NULL,
    route_seq INT NOT NULL DEFAULT 0,
    address TEXT,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_debtor_tenant_seq ON debtor(tenant_id, route_seq, name);

-- 3. Items & Catalog Seed
CREATE TABLE catalog_seed (
    vertical TEXT NOT NULL,
    sku TEXT NOT NULL,
    name TEXT NOT NULL,
    unit_code TEXT NOT NULL,
    step_milli BIGINT NOT NULL,
    max_qty_milli BIGINT NOT NULL,
    always_on_route BOOLEAN NOT NULL,
    aliases TEXT[] NOT NULL,
    qty_precision INT NOT NULL,
    default_rate_paise BIGINT NOT NULL,
    PRIMARY KEY (vertical, sku)
);

INSERT INTO catalog_seed (vertical, sku, name, unit_code, step_milli, max_qty_milli, always_on_route, aliases, qty_precision, default_rate_paise) VALUES
('milk', 'milk', 'दूध (Milk)', 'L', 500, 100000, TRUE, ARRAY['दूध','doodh','milk','l','ltr','लीटर'], 1, 6000),
('milk', 'dahi', 'दही (Curd)', 'pcs', 1000, 20000, FALSE, ARRAY['दही','dahi','curd'], 0, 4000),
('milk', 'paneer', 'पनीर (Paneer)', 'g', 50000, 5000000, FALSE, ARRAY['पनीर','paneer'], 0, 40),
('milk', 'pouch_extra', 'अतिरिक्त पाउच (Extra Pouch)', 'pcs', 1000, 50000, FALSE, ARRAY['पाउच','pouch','extra'], 0, 3000);

CREATE TABLE item (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    sku TEXT NOT NULL,
    name TEXT NOT NULL,
    unit_code TEXT NOT NULL,
    step_milli BIGINT NOT NULL,
    max_qty_milli BIGINT NOT NULL DEFAULT 1000000000,
    always_on_route BOOLEAN NOT NULL DEFAULT FALSE,
    aliases TEXT[] NOT NULL DEFAULT '{}',
    qty_precision INT NOT NULL DEFAULT 0,
    default_rate_paise BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_item_tenant_sku UNIQUE (tenant_id, sku)
);

CREATE TABLE debtor_item (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    debtor_id UUID NOT NULL REFERENCES debtor(id) ON DELETE CASCADE,
    item_id UUID NOT NULL REFERENCES item(id) ON DELETE CASCADE,
    default_qty_milli BIGINT NOT NULL DEFAULT 0,
    rate_paise BIGINT NOT NULL CHECK (rate_paise > 0),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_debtor_item UNIQUE (tenant_id, debtor_id, item_id)
);

-- 4. Partitioned Ledger Entry Table
CREATE TABLE ledger_entry (
    id                UUID NOT NULL,
    tenant_id         UUID NOT NULL,
    debtor_id         UUID NOT NULL,
    item_id           UUID NOT NULL,
    service_date      DATE NOT NULL,
    qty_milli         BIGINT NOT NULL CHECK (qty_milli >= 0 AND qty_milli <= 1000000000),
    rate_paise        BIGINT NOT NULL CHECK (rate_paise > 0),
    amount_paise      BIGINT NOT NULL CHECK (amount_paise >= 0),
    confirm_state     TEXT NOT NULL CHECK (confirm_state IN (
                        'PENDING_CONFIRM','CONFIRMED','AUTO_CONFIRMED',
                        'DISPUTED','LOCKED','VOIDED','SUPERSEDED')),
    auto_confirm_at   TIMESTAMPTZ NOT NULL,
    dispute_until     TIMESTAMPTZ NOT NULL,
    confirmed_via     TEXT CHECK (confirmed_via IN ('TAP', 'WA', 'AUTO', 'VENDOR_REJECT') OR confirmed_via IS NULL),
    dispute_count     INT NOT NULL DEFAULT 0,
    supersedes_id     UUID,
    recorder_user_id  UUID NOT NULL,
    recorder_role     TEXT NOT NULL CHECK (recorder_role IN ('OWNER', 'HELPER')),
    client_uuid       UUID NOT NULL,
    row_version       INT NOT NULL DEFAULT 1,
    created_at        TIMESTAMPTZ NOT NULL,
    updated_at        TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (id, service_date)
) PARTITION BY RANGE (service_date);

-- Default partition and initial range partitions for 2026-2027
CREATE TABLE ledger_entry_default PARTITION OF ledger_entry DEFAULT;

CREATE UNIQUE INDEX ledger_entry_idempotency
  ON ledger_entry (tenant_id, client_uuid, service_date);

CREATE UNIQUE INDEX ledger_entry_one_live
  ON ledger_entry (tenant_id, debtor_id, item_id, service_date)
  WHERE confirm_state NOT IN ('VOIDED', 'SUPERSEDED');

CREATE INDEX ledger_entry_auto_confirm
  ON ledger_entry (auto_confirm_at)
  WHERE confirm_state = 'PENDING_CONFIRM';

CREATE INDEX ledger_entry_lock
  ON ledger_entry (dispute_until)
  WHERE confirm_state IN ('CONFIRMED', 'AUTO_CONFIRMED', 'DISPUTED');

CREATE INDEX ledger_entry_debtor_day
  ON ledger_entry (tenant_id, debtor_id, service_date);

-- 5. Global Unpartitioned Idempotency Table (K7)
CREATE TABLE mutation_ack (
    tenant_id     UUID NOT NULL,
    client_uuid   UUID NOT NULL,
    mutation_type TEXT NOT NULL,
    service_date  DATE,
    payload_hash  TEXT NOT NULL,
    result        TEXT NOT NULL CHECK (result IN ('APPLIED', 'DUPLICATE', 'CONFLICT', 'REJECTED')),
    server_id     UUID,
    created_at    TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (tenant_id, client_uuid)
);

-- 6. Pull Event Log Table (K18, §11)
CREATE TABLE sync_event (
    tenant_id   UUID NOT NULL,
    rev         BIGINT NOT NULL,
    debtor_id   UUID,
    visibility  TEXT NOT NULL CHECK (visibility IN ('TENANT', 'DEBTOR')),
    op          TEXT NOT NULL,
    row_pk      UUID NOT NULL,
    payload     JSONB NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (tenant_id, rev)
);
CREATE INDEX sync_event_pull ON sync_event (tenant_id, rev, visibility, debtor_id);

-- 7. Payment Table (K6, §14, §23)
CREATE TABLE payment (
    id                  UUID NOT NULL PRIMARY KEY,
    tenant_id           UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    debtor_id           UUID NOT NULL REFERENCES debtor(id) ON DELETE CASCADE,
    amount_paise        BIGINT NOT NULL,
    status              TEXT NOT NULL CHECK (status IN ('LINK_OPEN', 'FAILED', 'POSTED', 'VOID_LINK')),
    method              TEXT NOT NULL CHECK (method IN ('CASH', 'UPI_GATEWAY', 'REFUND')),
    idempotency_key     TEXT,
    client_uuid         UUID,
    gateway             TEXT,
    gateway_link_id     TEXT,
    gateway_payment_id  TEXT,
    short_url           TEXT,
    collected_by_user_id UUID,
    note                TEXT,
    posted_at           TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_payment_amount_method CHECK (
        (method = 'REFUND' AND amount_paise < 0) OR
        (method != 'REFUND' AND amount_paise > 0)
    )
);
CREATE UNIQUE INDEX payment_gateway_pid ON payment (gateway, gateway_payment_id)
    WHERE gateway_payment_id IS NOT NULL;
CREATE UNIQUE INDEX payment_collect_idempotency ON payment (tenant_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
CREATE INDEX payment_debtor_status ON payment (tenant_id, debtor_id, status);

-- 8. Intents & Vacations
CREATE TABLE intent (
    id            UUID NOT NULL PRIMARY KEY,
    tenant_id     UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    debtor_id     UUID NOT NULL REFERENCES debtor(id) ON DELETE CASCADE,
    item_id       UUID NOT NULL REFERENCES item(id) ON DELETE CASCADE,
    service_date  DATE NOT NULL,
    qty_milli     BIGINT NOT NULL CHECK (qty_milli >= 0 AND qty_milli <= 1000000000),
    source        TEXT NOT NULL CHECK (source IN ('APP', 'WHATSAPP')),
    created_at    TIMESTAMPTZ NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_intent_round UNIQUE (tenant_id, debtor_id, item_id, service_date)
);

CREATE TABLE skip_window (
    id            UUID NOT NULL PRIMARY KEY,
    tenant_id     UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    debtor_id     UUID NOT NULL REFERENCES debtor(id) ON DELETE CASCADE,
    from_date     DATE NOT NULL,
    to_date       DATE NOT NULL,
    note          TEXT,
    created_by    UUID NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_skip_window_dates CHECK (from_date <= to_date)
);
CREATE INDEX idx_skip_window_lookup ON skip_window (tenant_id, debtor_id, from_date, to_date);

-- 9. Plans & Subscriptions (K22, §15)
CREATE TABLE plan (
    id              TEXT NOT NULL PRIMARY KEY,
    name            TEXT NOT NULL,
    price_paise     BIGINT NOT NULL CHECK (price_paise >= 0),
    interval_unit   TEXT NOT NULL CHECK (interval_unit IN ('MONTH', 'YEAR')),
    gst_inclusive   BOOLEAN NOT NULL DEFAULT TRUE,
    max_households  INT NOT NULL,
    max_helpers     INT NOT NULL DEFAULT 1,
    created_at      TIMESTAMPTZ NOT NULL
);

INSERT INTO plan (id, name, price_paise, interval_unit, gst_inclusive, max_households, max_helpers, created_at) VALUES
('trial', '14-Day Free Trial', 0, 'MONTH', TRUE, 40, 1, NOW()),
('khata', 'Khata Monthly', 29900, 'MONTH', TRUE, 80, 2, NOW()),
('route', 'Route Yearly', 299900, 'YEAR', TRUE, 200, 5, NOW());

CREATE TABLE subscription (
    id                      UUID NOT NULL PRIMARY KEY,
    tenant_id               UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    plan_id                 TEXT NOT NULL REFERENCES plan(id),
    status                  TEXT NOT NULL CHECK (status IN ('TRIAL', 'ACTIVE', 'PAST_DUE', 'EXPIRED', 'CANCELLED')),
    trial_ends_at           TIMESTAMPTZ,
    current_period_ends_at  TIMESTAMPTZ NOT NULL,
    razorpay_sub_id         TEXT,
    created_at              TIMESTAMPTZ NOT NULL,
    updated_at              TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_subscription_tenant UNIQUE (tenant_id)
);

-- 10. Operational Tables (Route Snapshot cache, Gateway Event log, Audit log)
CREATE TABLE route_stop_day (
    tenant_id     UUID NOT NULL REFERENCES tenant(id) ON DELETE CASCADE,
    service_date  DATE NOT NULL,
    debtor_id     UUID NOT NULL REFERENCES debtor(id) ON DELETE CASCADE,
    route_seq     INT NOT NULL,
    items_json    JSONB NOT NULL,
    has_skip      BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at    TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (tenant_id, service_date, debtor_id)
);

CREATE TABLE gateway_event (
    id            UUID NOT NULL PRIMARY KEY,
    gateway       TEXT NOT NULL,
    event_type    TEXT NOT NULL,
    event_id      TEXT NOT NULL,
    payload       JSONB NOT NULL,
    processed_at  TIMESTAMPTZ,
    created_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_gateway_event UNIQUE (gateway, event_id)
);

CREATE TABLE audit_event (
    id            UUID NOT NULL PRIMARY KEY,
    tenant_id     UUID NOT NULL,
    actor_user_id UUID NOT NULL,
    actor_role    TEXT NOT NULL,
    action        TEXT NOT NULL,
    entity_type   TEXT NOT NULL,
    entity_id     UUID NOT NULL,
    details       JSONB,
    created_at    TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_audit_event_tenant_created ON audit_event(tenant_id, created_at);

-- 11. Device Sessions (Refresh Tokens & Known Device Tracking, §12)
CREATE TABLE device_session (
    id                  UUID NOT NULL PRIMARY KEY,
    user_id             UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    device_id           TEXT NOT NULL,
    family_id           UUID NOT NULL,
    refresh_token_hash  TEXT NOT NULL UNIQUE,
    status              TEXT NOT NULL CHECK (status IN ('ACTIVE', 'USED', 'REVOKED')),
    expires_at          TIMESTAMPTZ NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL,
    updated_at          TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_device_session_device_status ON device_session (device_id, status);
CREATE INDEX idx_device_session_family ON device_session (family_id);
