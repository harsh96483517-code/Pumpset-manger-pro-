-- PumpSet Manager Pro database, schema version 1.
-- Money columns are integer paise, instants are epoch milliseconds, dates are epoch days.
-- Statements are separated by semicolons at the end of a line.

CREATE TABLE owner_profile (
    id            INTEGER PRIMARY KEY CHECK (id = 1),
    name          TEXT NOT NULL DEFAULT '',
    business_name TEXT NOT NULL DEFAULT 'PumpSet Services',
    address       TEXT NOT NULL DEFAULT '',
    mobile        TEXT NOT NULL DEFAULT ''
);

CREATE TABLE app_settings (
    id                 INTEGER PRIMARY KEY CHECK (id = 1),
    default_rate_paise INTEGER NOT NULL DEFAULT 15000 CHECK (default_rate_paise >= 0),
    oil_mode           TEXT NOT NULL DEFAULT 'GENERAL' CHECK (oil_mode IN ('GENERAL','CUSTOMER','PER_HOUR','MANUAL')),
    oil_value_paise    INTEGER NOT NULL DEFAULT 0 CHECK (oil_value_paise >= 0),
    stock_tracking     INTEGER NOT NULL DEFAULT 0,
    opening_stock_ml   INTEGER NOT NULL DEFAULT 0,
    round_to_rupee     INTEGER NOT NULL DEFAULT 1,
    theme_mode         TEXT NOT NULL DEFAULT 'AUTO' CHECK (theme_mode IN ('AUTO','LIGHT','DARK')),
    bill_prefix        TEXT NOT NULL DEFAULT 'PSM-',
    next_bill_no       INTEGER NOT NULL DEFAULT 1 CHECK (next_bill_no >= 1)
);

INSERT INTO owner_profile (id) VALUES (1);

INSERT INTO app_settings (id) VALUES (1);

CREATE TABLE customer (
    id                INTEGER PRIMARY KEY AUTOINCREMENT,
    name              TEXT NOT NULL CHECK (length(trim(name)) > 0),
    mobile            TEXT NOT NULL DEFAULT '',
    village           TEXT NOT NULL DEFAULT '',
    address           TEXT NOT NULL DEFAULT '',
    notes             TEXT NOT NULL DEFAULT '',
    hourly_rate_paise INTEGER CHECK (hourly_rate_paise IS NULL OR hourly_rate_paise >= 0),
    oil_mode          TEXT CHECK (oil_mode IS NULL OR oil_mode IN ('GENERAL','CUSTOMER','PER_HOUR','MANUAL')),
    oil_value_paise   INTEGER CHECK (oil_value_paise IS NULL OR oil_value_paise >= 0),
    created_at        INTEGER NOT NULL,
    updated_at        INTEGER NOT NULL
);

CREATE INDEX idx_customer_name ON customer (name COLLATE NOCASE);

CREATE TABLE pump_session (
    id                    INTEGER PRIMARY KEY AUTOINCREMENT,
    customer_id           INTEGER NOT NULL REFERENCES customer (id) ON DELETE CASCADE,
    status                TEXT NOT NULL CHECK (status IN ('RUNNING','PAUSED','COMPLETED')),
    start_at              INTEGER NOT NULL,
    end_at                INTEGER,
    last_resume_at        INTEGER,
    accumulated_ms        INTEGER NOT NULL DEFAULT 0 CHECK (accumulated_ms >= 0),
    manual_entry          INTEGER NOT NULL DEFAULT 0,
    rate_paise            INTEGER NOT NULL DEFAULT 0,
    gross_paise           INTEGER NOT NULL DEFAULT 0,
    oil_mode              TEXT NOT NULL DEFAULT 'GENERAL' CHECK (oil_mode IN ('GENERAL','CUSTOMER','PER_HOUR','MANUAL')),
    oil_deduction_paise   INTEGER NOT NULL DEFAULT 0,
    other_deduction_paise INTEGER NOT NULL DEFAULT 0,
    net_paise             INTEGER NOT NULL DEFAULT 0,
    oil_ml                INTEGER NOT NULL DEFAULT 0,
    notes                 TEXT NOT NULL DEFAULT '',
    created_at            INTEGER NOT NULL
);

CREATE INDEX idx_session_customer ON pump_session (customer_id, start_at);

CREATE INDEX idx_session_start ON pump_session (start_at);

-- Only one session can be running or paused at any time.
CREATE UNIQUE INDEX idx_one_active_session ON pump_session ((1)) WHERE status <> 'COMPLETED';

CREATE TABLE bill (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    bill_no     TEXT NOT NULL UNIQUE,
    customer_id INTEGER NOT NULL REFERENCES customer (id) ON DELETE CASCADE,
    session_id  INTEGER UNIQUE REFERENCES pump_session (id) ON DELETE CASCADE,
    start_at    INTEGER NOT NULL,
    end_at      INTEGER NOT NULL,
    duration_ms INTEGER NOT NULL CHECK (duration_ms >= 0),
    rate_paise  INTEGER NOT NULL,
    gross_paise INTEGER NOT NULL,
    oil_paise   INTEGER NOT NULL,
    other_paise INTEGER NOT NULL,
    net_paise   INTEGER NOT NULL,
    notes       TEXT NOT NULL DEFAULT '',
    created_at  INTEGER NOT NULL
);

CREATE INDEX idx_bill_customer ON bill (customer_id, start_at);

CREATE TABLE payment (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    customer_id  INTEGER NOT NULL REFERENCES customer (id) ON DELETE CASCADE,
    bill_id      INTEGER REFERENCES bill (id) ON DELETE SET NULL,
    amount_paise INTEGER NOT NULL CHECK (amount_paise > 0),
    method       TEXT NOT NULL CHECK (method IN ('CASH','UPI','BANK')),
    paid_at      INTEGER NOT NULL,
    note         TEXT NOT NULL DEFAULT '',
    created_at   INTEGER NOT NULL
);

CREATE INDEX idx_payment_customer ON payment (customer_id, paid_at);

CREATE INDEX idx_payment_bill ON payment (bill_id);

CREATE TABLE expense (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    date_day     INTEGER NOT NULL,
    category     TEXT NOT NULL,
    title        TEXT NOT NULL CHECK (length(trim(title)) > 0),
    amount_paise INTEGER NOT NULL CHECK (amount_paise > 0),
    scope        TEXT NOT NULL DEFAULT 'GENERAL' CHECK (scope IN ('GENERAL','CUSTOMER')),
    customer_id  INTEGER REFERENCES customer (id) ON DELETE CASCADE,
    notes        TEXT NOT NULL DEFAULT '',
    created_at   INTEGER NOT NULL,
    CHECK (scope = 'GENERAL' OR customer_id IS NOT NULL)
);

CREATE INDEX idx_expense_day ON expense (date_day);

CREATE TABLE oil_purchase (
    id                   INTEGER PRIMARY KEY AUTOINCREMENT,
    purchase_day         INTEGER NOT NULL,
    oil_type             TEXT NOT NULL CHECK (length(trim(oil_type)) > 0),
    quantity_ml          INTEGER NOT NULL CHECK (quantity_ml > 0),
    price_per_litre_paise INTEGER NOT NULL CHECK (price_per_litre_paise >= 0),
    total_paise          INTEGER NOT NULL CHECK (total_paise >= 0),
    shop                 TEXT NOT NULL DEFAULT '',
    notes                TEXT NOT NULL DEFAULT '',
    created_at           INTEGER NOT NULL
);

CREATE INDEX idx_oil_day ON oil_purchase (purchase_day);
