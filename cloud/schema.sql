-- worker.js প্রথমবার চললে টেবিলগুলো নিজেই তৈরি করে; এটা শুধু দেখার জন্য।
CREATE TABLE IF NOT EXISTS users (id TEXT PRIMARY KEY, email TEXT UNIQUE NOT NULL, display_name TEXT, avatar_base64 TEXT, auth_type TEXT NOT NULL, pin_hash TEXT, created_at INTEGER NOT NULL, schedule TEXT DEFAULT 'weekly');
CREATE TABLE IF NOT EXISTS backups (user_id TEXT PRIMARY KEY, data_json TEXT NOT NULL, size_bytes INTEGER NOT NULL, updated_at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS tries (who TEXT PRIMARY KEY, n INTEGER NOT NULL, until INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS creds (user_id TEXT PRIMARY KEY, code TEXT, since INTEGER NOT NULL DEFAULT 0);
