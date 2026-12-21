-- Ozone Social D1 Schema (free-tier friendly, indexed for low row scans)

CREATE TABLE IF NOT EXISTS profiles (
  uid TEXT PRIMARY KEY,
  username TEXT NOT NULL UNIQUE COLLATE NOCASE,
  display_name TEXT NOT NULL,
  avatar_url TEXT,
  bio TEXT DEFAULT '',
  invite_policy TEXT NOT NULL DEFAULT 'EVERYONE',
  pub_key TEXT,
  auth_token_hash TEXT NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS threads (
  id TEXT PRIMARY KEY,
  type TEXT NOT NULL,
  member_set_key TEXT,
  title TEXT,
  is_custom_group INTEGER NOT NULL DEFAULT 0,
  active_session_id TEXT,
  active_track_title TEXT,
  active_session_host_uid TEXT,
  active_session_join_code TEXT,
  updated_at INTEGER NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_threads_member_set_auto
  ON threads(member_set_key)
  WHERE is_custom_group = 0 AND member_set_key IS NOT NULL;

CREATE TABLE IF NOT EXISTS thread_members (
  thread_id TEXT NOT NULL,
  uid TEXT NOT NULL,
  is_request INTEGER NOT NULL DEFAULT 0,
  last_read_at INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (thread_id, uid)
);

CREATE INDEX IF NOT EXISTS idx_thread_members_uid
  ON thread_members(uid);

CREATE TABLE IF NOT EXISTS messages (
  id TEXT PRIMARY KEY,
  thread_id TEXT NOT NULL,
  sender_uid TEXT NOT NULL,
  kind TEXT NOT NULL,
  body TEXT,
  payload_json TEXT,
  created_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_messages_thread_created
  ON messages(thread_id, created_at DESC);

CREATE TABLE IF NOT EXISTS listening_notes (
  uid TEXT PRIMARY KEY,
  track_title TEXT NOT NULL,
  is_live INTEGER NOT NULL DEFAULT 0,
  expires_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_listening_notes_expires
  ON listening_notes(expires_at);
