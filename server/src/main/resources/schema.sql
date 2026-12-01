-- Los importes se guardan en centavos MXN y las fechas en milisegundos desde 1970.
-- La columna seq conserva el orden en que se registraron las filas.

-- Una fila indica que la base ya recibió los datos iniciales.
CREATE TABLE IF NOT EXISTS wallet_meta (
    id INT PRIMARY KEY CHECK (id = 1)
);

CREATE TABLE IF NOT EXISTS accounts (
    seq BIGSERIAL,
    id TEXT PRIMARY KEY,
    username TEXT NOT NULL,
    name TEXT NOT NULL,
    role TEXT NOT NULL,
    career TEXT NOT NULL,
    email TEXT NOT NULL,
    status TEXT NOT NULL,
    balance_cents BIGINT NOT NULL CHECK (balance_cents >= 0),
    must_change_password BOOLEAN NOT NULL,
    photo_base64 TEXT,
    password_hash TEXT NOT NULL,
    deleted BOOLEAN NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS accounts_username ON accounts (lower(username));

CREATE TABLE IF NOT EXISTS products (
    seq BIGSERIAL,
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    description TEXT NOT NULL,
    price_cents BIGINT NOT NULL CHECK (price_cents > 0),
    available BOOLEAN NOT NULL,
    archived BOOLEAN NOT NULL
);

CREATE TABLE IF NOT EXISTS movements (
    seq BIGSERIAL,
    id TEXT PRIMARY KEY,
    student_id TEXT NOT NULL REFERENCES accounts (id),
    kind TEXT NOT NULL,
    title TEXT NOT NULL,
    amount_cents BIGINT NOT NULL,
    balance_after_cents BIGINT NOT NULL,
    created_at BIGINT NOT NULL,
    method TEXT NOT NULL,
    order_id TEXT
);

CREATE TABLE IF NOT EXISTS orders (
    seq BIGSERIAL,
    id TEXT PRIMARY KEY,
    student_id TEXT NOT NULL REFERENCES accounts (id),
    amount_cents BIGINT NOT NULL,
    created_at BIGINT NOT NULL,
    paid BOOLEAN NOT NULL
);

CREATE TABLE IF NOT EXISTS order_lines (
    order_id TEXT NOT NULL REFERENCES orders (id),
    position INT NOT NULL,
    product_id TEXT NOT NULL,
    name TEXT NOT NULL,
    quantity INT NOT NULL,
    unit_price_cents BIGINT NOT NULL,
    PRIMARY KEY (order_id, position)
);

-- QR temporales (acceso o pago).
CREATE TABLE IF NOT EXISTS qr_tokens (
    seq BIGSERIAL,
    id TEXT PRIMARY KEY,
    purpose TEXT NOT NULL,
    student_id TEXT NOT NULL REFERENCES accounts (id),
    order_id TEXT,
    expires_at BIGINT NOT NULL,
    consumed BOOLEAN NOT NULL
);

-- Evita cobrar o recargar dos veces cuando la app reintenta (Idempotency-Key).
CREATE TABLE IF NOT EXISTS receipts (
    seq BIGSERIAL,
    operation_key TEXT PRIMARY KEY,
    fingerprint TEXT NOT NULL,
    movement_id TEXT NOT NULL REFERENCES movements (id),
    balance_cents BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS audit_log (
    seq BIGSERIAL,
    id TEXT PRIMARY KEY,
    actor_id TEXT NOT NULL,
    actor_name TEXT NOT NULL,
    target_id TEXT NOT NULL,
    target_type TEXT NOT NULL,
    action TEXT NOT NULL,
    details TEXT NOT NULL,
    created_at BIGINT NOT NULL
);

-- Solo se guarda el SHA-256 del permiso biométrico.
CREATE TABLE IF NOT EXISTS biometric_grants (
    seq BIGSERIAL,
    id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL REFERENCES accounts (id),
    token_hash TEXT NOT NULL,
    expires_at BIGINT NOT NULL
);

-- Torniquetes y cajas. De cada sticker solo se guarda el SHA-256.
CREATE TABLE IF NOT EXISTS terminals (
    seq BIGSERIAL,
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    kind TEXT NOT NULL,
    active BOOLEAN NOT NULL,
    code_hash TEXT UNIQUE
);

-- QR fijo que muestra el panel. Es público (se ve en pantalla), por eso se guarda completo.
ALTER TABLE terminals ADD COLUMN IF NOT EXISTS qr_code TEXT UNIQUE;

CREATE TABLE IF NOT EXISTS charges (
    seq BIGSERIAL,
    id TEXT PRIMARY KEY,
    terminal_id TEXT NOT NULL REFERENCES terminals (id),
    amount_cents BIGINT NOT NULL,
    created_at BIGINT NOT NULL,
    status TEXT NOT NULL,
    student_name TEXT,
    movement_id TEXT REFERENCES movements (id)
);

CREATE TABLE IF NOT EXISTS charge_lines (
    charge_id TEXT NOT NULL REFERENCES charges (id),
    position INT NOT NULL,
    product_id TEXT NOT NULL,
    name TEXT NOT NULL,
    quantity INT NOT NULL,
    unit_price_cents BIGINT NOT NULL,
    PRIMARY KEY (charge_id, position)
);
