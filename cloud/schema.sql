CREATE TABLE IF NOT EXISTS users (
  id TEXT PRIMARY KEY,
  email TEXT UNIQUE NOT NULL,
  auth_type TEXT NOT NULL, -- 'google' or 'pin'
  pin_hash TEXT,           -- SHA-256 hash (only for 'pin')
  created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS backups (
  user_id TEXT PRIMARY KEY,
  data_json TEXT NOT NULL, -- favorites, playlists, history, settings
  size_bytes INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
