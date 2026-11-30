CREATE TABLE IF NOT EXISTS crash_reports (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  app_version TEXT NOT NULL,
  summary_redacted TEXT NOT NULL,
  stack_redacted TEXT NOT NULL,
  stack_hash TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  status TEXT NOT NULL DEFAULT 'new' CHECK(status IN ('new','reviewed','resolved'))
);
CREATE INDEX IF NOT EXISTS crash_reports_user_created ON crash_reports(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS crash_reports_hash ON crash_reports(stack_hash, created_at DESC);

CREATE TABLE IF NOT EXISTS admin_audit_log (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  actor_user_id TEXT NOT NULL,
  action TEXT NOT NULL,
  target_id TEXT NOT NULL DEFAULT '',
  outcome TEXT NOT NULL,
  created_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS admin_audit_created ON admin_audit_log(created_at DESC);

CREATE TABLE IF NOT EXISTS app_update_manifest (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  version_code INTEGER NOT NULL UNIQUE,
  version_name TEXT NOT NULL,
  min_supported_version INTEGER NOT NULL DEFAULT 1,
  apk_url TEXT NOT NULL,
  apk_sha256 TEXT NOT NULL,
  signer_sha256 TEXT NOT NULL,
  release_notes TEXT NOT NULL,
  published_at INTEGER NOT NULL,
  revoked INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS app_update_latest ON app_update_manifest(revoked, version_code DESC);
