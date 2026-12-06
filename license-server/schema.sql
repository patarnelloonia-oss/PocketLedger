CREATE TABLE IF NOT EXISTS license_codes (
  code TEXT PRIMARY KEY,
  plan TEXT NOT NULL DEFAULT '永久 Pro 会员',
  max_devices INTEGER NOT NULL DEFAULT 2,
  bound_devices TEXT NOT NULL DEFAULT '[]',
  status TEXT NOT NULL DEFAULT 'active',
  note TEXT NOT NULL DEFAULT '',
  created_at INTEGER NOT NULL,
  activated_at INTEGER
);

CREATE INDEX IF NOT EXISTS idx_license_status ON license_codes(status);
CREATE INDEX IF NOT EXISTS idx_license_created_at ON license_codes(created_at DESC);
