// node cloud/test.mjs : worker.js-কে মেমোরির SQLite দিয়ে চালিয়ে দেখা
import { DatabaseSync } from "node:sqlite";
import { readFileSync, writeFileSync, mkdtempSync } from "node:fs";
import { createHash } from "node:crypto";
import { tmpdir } from "node:os";
import { join } from "node:path";
const f = join(mkdtempSync(join(tmpdir(), "w-")), "w.mjs");
writeFileSync(f, readFileSync(new URL("./worker.js", import.meta.url)));
const w = (await import(f)).default;
const sql = new DatabaseSync(":memory:");
// আগের server-এর টেবিল ও অ্যাকাউন্ট, যেমন আছে
sql.exec("CREATE TABLE users (id TEXT PRIMARY KEY, email TEXT UNIQUE NOT NULL, display_name TEXT, avatar_base64 TEXT, backup_schedule TEXT DEFAULT 'weekly', auth_type TEXT NOT NULL, pin_hash TEXT, created_at INTEGER NOT NULL, schedule TEXT DEFAULT 'weekly'); CREATE TABLE backups (user_id TEXT PRIMARY KEY, data_json TEXT NOT NULL, size_bytes INTEGER NOT NULL, updated_at INTEGER NOT NULL)");
const sha = (s) => createHash("sha256").update(s).digest("hex");
sql.prepare("INSERT INTO users (id,email,auth_type,pin_hash,created_at,schedule) VALUES ('u1','old@x.com','pin',?,1,'daily')").run(sha("old@x.com:1234"));
sql.prepare("INSERT INTO users (id,email,auth_type,created_at) VALUES ('g1','goog@x.com','google',1)").run();
sql.exec("INSERT INTO backups VALUES ('u1','{\"fav\":[\"yt:a\"]}',16,5)");
const stmt = (q, a = []) => ({
  bind: (...b) => stmt(q, b), first: async () => sql.prepare(q).get(...a) ?? null,
  run: async () => sql.prepare(q).run(...a) });
const env = { TOKEN_SECRET: "", "smartsur-backup-db": { prepare: (q) => stmt(q), batch: async (l) => { for (const s of l) await s.run(); } } };
const call = async (m, p, b, t, ip = "1.1.1.1") => {
  const r = await w.fetch(new Request("https://x" + p, { method: m, body: b === undefined ? undefined : typeof b === "string" ? b : JSON.stringify(b), headers: { "CF-Connecting-IP": ip, ...(t ? { Authorization: "Bearer " + t } : {}) } }), env);
  return { s: r.status, ...(await r.json()) };
};
let bad = 0;
const ok = (n, c, x = "") => { console.log((c ? "ok    " : "FAIL  ") + n, c ? "" : JSON.stringify(x)); if (!c) bad++; };
let r = await call("POST", "/auth/pin", { email: "Old@x.com ", pin: "1234" });
ok("পুরোনো অ্যাকাউন্ট ৪ সংখ্যার PIN-এ ঢোকে, সময়সূচি আসে", r.token && r.schedule === "daily", r);
const t = r.token;
ok("hash নতুন ধরনে বদলায়", sql.prepare("SELECT pin_hash h FROM users WHERE id='u1'").get().h.startsWith("v2:"));
r = await call("POST", "/auth/pin", { email: "old@x.com", pin: "1234" }); ok("আবার ঢোকে", !!r.token, r);
r = await call("GET", "/sync/restore", undefined, t); ok("আগের ব্যাকআপ আছে", r.data?.fav[0] === "yt:a", r);
r = await call("POST", "/sync/backup", { fav: ["yt:বাংলা"] }, t); ok("ব্যাকআপ", r.ok, r);
r = await call("GET", "/sync/restore", undefined, t); ok("ব্যাকআপ ফেরে", r.data.fav[0] === "yt:বাংলা", r);
r = await call("POST", "/sync/backup", "nonsense", t); ok("ভাঙা ব্যাকআপ নেয় না", r.s === 413, r);
r = await call("POST", "/sync/backup", { x: "a".repeat(1600000) }, t); ok("বেশি বড় নেয় না", r.s === 413, r);
r = await call("POST", "/profile/avatar", { avatar_base64: "data:image/jpeg;base64,AAAA" }, t); ok("ছবি", r.ok, r);
r = await call("POST", "/sync/schedule", { schedule: "monthly" }, t); ok("সময়সূচি", r.ok, r);
r = await call("POST", "/auth/pin", { email: "old@x.com", pin: "1234" }); ok("লগইনে ছবি ও সময়সূচি ফেরে", r.avatar_base64 && r.schedule === "monthly", r);
r = await call("POST", "/auth/pin", { email: "goog@x.com", pin: "999999" }); ok("Google অ্যাকাউন্টে PIN দিয়ে ঢোকা যায় না", r.s === 401 && !r.token, r);
r = await call("POST", "/auth/pin", { email: "new@x.com", pin: "1234" }); ok("নতুন অ্যাকাউন্টে ছোট PIN নয়", r.code === "short_pin", r);
r = await call("POST", "/auth/pin", { email: "new@x.com", pin: "123456" }); ok("নতুন অ্যাকাউন্ট", !!r.token, r);
r = await call("GET", "/sync/restore", undefined, r.token); ok("অন্যের ব্যাকআপ দেখা যায় না", r.ok && r.data === null, r);
const p = Buffer.from(JSON.stringify({ uid: "u1", email: "old@x.com", exp: Date.now() + 1e9 })).toString("base64");
r = await call("GET", "/sync/restore", undefined, p + "." + sha(p + ".smartsur-default-secret")); ok("সাধারণ চাবির token চলে না", r.s === 401, r);
r = await call("GET", "/sync/restore", undefined, t.slice(0, -1) + (t.endsWith("0") ? "1" : "0")); ok("বদলানো token চলে না", r.s === 401, r);
const many = await Promise.all(Array.from({ length: 12 }, (_, i) => call("POST", "/auth/pin", { email: "old@x.com", pin: "00" + (10 + i) }, null, "2.2.2." + i)));
ok("৫ বারের পর আটকায়", many.filter((x) => x.s === 401).length === 5 && many.filter((x) => x.s === 429).length === 7, many.map((x) => x.s));
r = await call("POST", "/auth/pin", { email: "old@x.com", pin: "1234" }); ok("আটকানো অবস্থায় ঠিক PIN-ও নয়", r.s === 429, r);
sql.exec("UPDATE tries SET until = 1"); r = await call("POST", "/auth/pin", { email: "old@x.com", pin: "1234" }); ok("সময় পেরোলে আবার ঢোকে", !!r.token, r);
r = await call("GET", "/", undefined); ok("চালু আছে", r.version === 2, r);
process.exit(bad ? 1 : 0);
