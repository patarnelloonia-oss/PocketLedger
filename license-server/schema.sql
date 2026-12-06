CREATE TABLE IF NOT EXISTS license_codes (
  code TEXT PRIMARY KEY,
  plan TEXT NOT NULL DEFAULT '永久 Pro 会员',
  max_devices INTEGER NOT NULL DEFAULT 1,
  bound_devices TEXT NOT NULL DEFAULT '[]',
  status TEXT NOT NULL DEFAULT 'active',
  note TEXT NOT NULL DEFAULT '',
  created_at INTEGER NOT NULL,
  activated_at INTEGER
);

CREATE TABLE IF NOT EXISTS devices (
  device_id TEXT PRIMARY KEY,
  is_pro INTEGER NOT NULL DEFAULT 0,
  activated_code TEXT,
  plan TEXT,
  first_seen_at INTEGER NOT NULL,
  last_seen_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS device_usage (
  device_id TEXT NOT NULL,
  year_month TEXT NOT NULL,
  used_count INTEGER NOT NULL DEFAULT 0,
  updated_at INTEGER NOT NULL,
  PRIMARY KEY (device_id, year_month)
);

CREATE TABLE IF NOT EXISTS app_settings (
  key TEXT PRIMARY KEY,
  value TEXT NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS payment_orders (
  order_id TEXT PRIMARY KEY,
  device_id TEXT NOT NULL,
  base_amount_cents INTEGER NOT NULL,
  pay_amount_cents INTEGER NOT NULL,
  status TEXT NOT NULL DEFAULT 'pending',
  issued_code TEXT,
  created_at INTEGER NOT NULL,
  expires_at INTEGER NOT NULL,
  paid_at INTEGER
);

CREATE INDEX IF NOT EXISTS idx_license_status ON license_codes(status);
CREATE INDEX IF NOT EXISTS idx_license_created_at ON license_codes(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_status_amount ON payment_orders(status, pay_amount_cents);
CREATE INDEX IF NOT EXISTS idx_orders_created_at ON payment_orders(created_at DESC);
