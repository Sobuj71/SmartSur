// SmartSur ব্যাকআপ server (Cloudflare Workers + D1, binding: DB)।
// টেবিল ও গোপন চাবি নিজেই তৈরি হয়; এই ফাইলে কোনো গোপন কথা নেই।

const DAY = 86400000;
const TOKEN_LIFE = 60 * DAY;
const ROUNDS = 10000;
const MAX_BACKUP = 1500000;   // D1-এর এক সারির সীমা ২ MB
const MAX_AVATAR = 200000;
const MIN_PASSWORD = 8;
const EMAIL_TRIES = 5, IP_TRIES = 30;

/** D1 যে নামেই যুক্ত থাকুক; dashboard-এ নামটা আলাদা হতে পারে। */
const findDb = (env) => [env.DB, ...Object.values(env)].find((x) => x && typeof x.prepare === "function" && typeof x.batch === "function");

let ready = null;   // প্রতি isolate-এ একবার

const enc = new TextEncoder();
const hex = (buf) => Array.from(new Uint8Array(buf)).map((b) => b.toString(16).padStart(2, "0")).join("");
const sha256 = async (s) => hex(await crypto.subtle.digest("SHA-256", enc.encode(s)));

async function hmac(secret, s) {
  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return hex(await crypto.subtle.sign("HMAC", key, enc.encode(s)));
}

function same(a, b) {
  if (a.length !== b.length) return false;
  let d = 0;
  for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
}

const pack = (o) => btoa(String.fromCharCode(...enc.encode(JSON.stringify(o)))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const unpack = (s) => JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0))));

async function stretch(word, salt, rounds) {
  const key = await crypto.subtle.importKey("raw", enc.encode(word), "PBKDF2", false, ["deriveBits"]);
  return hex(await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt: enc.encode(salt), iterations: rounds }, key, 256));
}

/** পাসওয়ার্ডের ছাপ; আসল পাসওয়ার্ড কোথাও রাখা হয় না। বিনা খরচের Workers-এর CPU সীমার মধ্যে থাকার মতো ধাপ। */
async function seal(word) {
  const salt = hex(crypto.getRandomValues(new Uint8Array(16)));
  return "v3:" + ROUNDS + ":" + salt + ":" + (await stretch(word, salt, ROUNDS));
}

async function opens(stored, email, word, secret) {
  if (stored.startsWith("v2:")) return same(stored.slice(3), await hmac(secret, "pin:" + email + ":" + word));   // version 2 server-এ রাখা PIN
  const [v, rounds, salt, hash] = stored.split(":");
  return v === "v3" ? same(hash, await stretch(word, salt, Number(rounds))) : same(stored, await sha256(email + ":" + word));
}

const clean = (c) => String(c || "").toUpperCase().replace(/[^A-Z0-9]/g, "");

/** ২০ অক্ষরের উদ্ধার কোড (১০০ bit); শুধু ছাপটা জমা থাকে, তাই একবারই দেখানো যায়। */
async function newCode(db, secret, uid) {
  const abc = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const raw = Array.from(crypto.getRandomValues(new Uint8Array(20))).map((x) => abc[x & 31]).join("");
  await db.prepare("INSERT INTO creds (user_id, code, since) VALUES (?, ?, 0) ON CONFLICT(user_id) DO UPDATE SET code = excluded.code")
    .bind(uid, await hmac(secret, "code:" + raw)).run();
  return raw.match(/.{5}/g).join("-");
}

const signOutOthers = (db, uid, now) =>
  db.prepare("INSERT INTO creds (user_id, code, since) VALUES (?, NULL, ?) ON CONFLICT(user_id) DO UPDATE SET since = excluded.since").bind(uid, now).run();

async function setup(env, db) {
  await db.batch([
    db.prepare("CREATE TABLE IF NOT EXISTS users (id TEXT PRIMARY KEY, email TEXT UNIQUE NOT NULL, display_name TEXT, avatar_base64 TEXT, auth_type TEXT NOT NULL, pin_hash TEXT, created_at INTEGER NOT NULL, schedule TEXT DEFAULT 'weekly')"),
    db.prepare("CREATE TABLE IF NOT EXISTS backups (user_id TEXT PRIMARY KEY, data_json TEXT NOT NULL, size_bytes INTEGER NOT NULL, updated_at INTEGER NOT NULL)"),
    db.prepare("CREATE TABLE IF NOT EXISTS tries (who TEXT PRIMARY KEY, n INTEGER NOT NULL, until INTEGER NOT NULL)"),
    db.prepare("CREATE TABLE IF NOT EXISTS creds (user_id TEXT PRIMARY KEY, code TEXT, since INTEGER NOT NULL DEFAULT 0)"),
    db.prepare("CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)"),
    db.prepare("INSERT OR IGNORE INTO meta (k, v) VALUES ('secret', ?)").bind(hex(crypto.getRandomValues(new Uint8Array(32)))),
  ]);
  const own = env.TOKEN_SECRET || "";
  if (own.length >= 24) return own;
  return (await db.prepare("SELECT v FROM meta WHERE k = 'secret'").first()).v;
}

/** চেষ্টাটা আগে গোনা হয়, তারপর PIN দেখা; তাই একসাথে অনেক চেষ্টা পাঠিয়েও লাভ নেই। true হলে আটকানো। */
async function blocked(db, who, max, now) {
  const r = await db.prepare(
    `INSERT INTO tries (who, n, until) VALUES (?1, 1, ?2)
     ON CONFLICT(who) DO UPDATE SET
       n = CASE WHEN until <= ?3 THEN 1 ELSE n + 1 END,
       until = CASE WHEN until <= ?3 OR n < ?4 THEN ?2 ELSE until END
     RETURNING n`
  ).bind(who, now + 15 * 60000, now, max).first();
  return r.n > max;
}

export default {
  async fetch(request, env) {
    const json = (data, status = 200) =>
      new Response(JSON.stringify(data), { status, headers: { "Content-Type": "application/json", "Cache-Control": "no-store" } });
    const path = new URL(request.url).pathname;
    const is = (m, p) => request.method === m && path === p;
    try {
      const db = findDb(env);
      if (!db) return json({ ok: false, error: "Database is not connected" }, 500);
      if (!ready) ready = setup(env, db).catch((e) => { ready = null; throw e; });
      const secret = await ready;
      const now = Date.now();

      const token = async (uid) => {
        const p = pack({ uid, iat: now, exp: now + TOKEN_LIFE });
        return p + "." + (await hmac(secret, "token:" + p));
      };
      const user = async () => {
        const [p, sig] = (request.headers.get("Authorization") || "").replace(/^Bearer /, "").split(".");
        if (!p || !sig || !same(sig, await hmac(secret, "token:" + p))) return null;
        const d = unpack(p);
        if (!(d.exp > now)) return null;
        // পাসওয়ার্ড বদলালে তার আগের সব লগইন বাতিল
        const c = await db.prepare("SELECT since FROM creds WHERE user_id = ?").bind(d.uid).first();
        return c && c.since > (d.iat || 0) ? null : d;
      };
      // মেয়াদ অর্ধেকের কম থাকলে সাথে নতুন token, যাতে ব্যবহার করলে কখনো বের না হয়ে যায়
      const renew = async (u) => (u.exp - now < TOKEN_LIFE / 2 ? { token: await token(u.uid) } : {});
      const body = async (max) => {
        if (Number(request.headers.get("Content-Length") || 0) > max) return null;
        const s = await request.text();
        if (enc.encode(s).length > max) return null;
        try {
          const o = JSON.parse(s);
          return o && typeof o === "object" && !Array.isArray(o) ? { s, o } : null;
        } catch (e) {
          return null;
        }
      };

      // ---------- ঢোকা, নতুন অ্যাকাউন্ট, পাসওয়ার্ড ভুলে গেলে ----------
      const profile = async (u, secretWord, more = {}) => {
        const c = await db.prepare("SELECT code FROM creds WHERE user_id = ?").bind(u.id).first();
        return json({
          token: await token(u.id), email: u.email, user_id: u.id, display_name: u.display_name || null, avatar_base64: u.avatar_base64 || null,
          schedule: u.schedule || "weekly", has_recovery: !!(c && c.code), weak: secretWord.length < MIN_PASSWORD, ...more,
        });
      };
      // /auth/pin পুরোনো সংস্করণের অ্যাপের জন্য; অ্যাকাউন্ট না থাকলে সেটা নিজেই খোলে
      if (request.method === "POST" && ["/auth/pin", "/auth/login", "/auth/signup", "/auth/reset"].includes(path)) {
        const b = await body(2000);
        const email = String((b && b.o.email) || "").trim().toLowerCase();
        const word = String((b && (b.o.password || b.o.pin)) || "");
        if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) || email.length > 200 || word.length < 4 || word.length > 200) {
          return json({ error: "Enter a valid email and password", code: "bad_input" }, 400);
        }
        const old = path === "/auth/pin", reset = path === "/auth/reset", signup = path === "/auth/signup";
        if ((signup || reset) && word.length < MIN_PASSWORD) return json({ error: "Use at least 8 characters", code: "short_password" }, 400);
        const ip = "ip:" + (request.headers.get("CF-Connecting-IP") || "?"), who = (reset ? "r:" : "e:") + email;
        if ((await blocked(db, ip, IP_TRIES, now)) || (await blocked(db, who, EMAIL_TRIES, now))) {
          return json({ error: "Too many tries. Wait 15 minutes.", code: "locked" }, 429);
        }
        const forget = () => db.prepare("DELETE FROM tries WHERE who = ? OR until < ?").bind(who, now - DAY).run();
        const u = await db.prepare("SELECT * FROM users WHERE email = ?").bind(email).first();

        if (signup || (old && !u)) {
          if (u) return json({ error: "This email already has an account", code: "exists" }, 409);
          if (word.length < 6) return json({ error: "Use at least 6 characters", code: "short_password" }, 400);
          const n = { id: crypto.randomUUID(), email };
          await db.prepare("INSERT INTO users (id, email, auth_type, pin_hash, created_at) VALUES (?, ?, 'pin', ?, ?)").bind(n.id, email, await seal(word), now).run();
          await forget();
          return profile(n, word, signup ? { recovery: await newCode(db, secret, n.id), has_recovery: true } : {});
        }
        if (reset) {
          const c = u && (await db.prepare("SELECT code FROM creds WHERE user_id = ?").bind(u.id).first());
          if (!c || !c.code || !same(c.code, await hmac(secret, "code:" + clean(b.o.code)))) return json({ error: "Wrong email or recovery code", code: "wrong_code" }, 401);
          await db.prepare("UPDATE users SET pin_hash = ?, auth_type = 'pin' WHERE id = ?").bind(await seal(word), u.id).run();
          const code = await newCode(db, secret, u.id);   // ব্যবহৃত কোড আর চলে না
          await signOutOthers(db, u.id, now);
          await db.prepare("DELETE FROM tries WHERE who IN (?, ?)").bind("r:" + email, "e:" + email).run();
          return profile(u, word, { recovery: code, has_recovery: true });
        }
        if (!u || u.auth_type !== "pin" || !u.pin_hash || !(await opens(u.pin_hash, email, word, secret))) {
          return json({ error: "Wrong email or password", code: "wrong_password" }, 401);
        }
        if (!u.pin_hash.startsWith("v3:")) await db.prepare("UPDATE users SET pin_hash = ? WHERE id = ?").bind(await seal(word), u.id).run();
        await forget();
        return profile(u, word);
      }

      const known = ["/sync/backup", "/sync/restore", "/profile/avatar", "/sync/schedule", "/account/password", "/account/recovery"];
      if (!known.includes(path)) return json({ status: "SmartSur Backup API running", version: 3 }, path === "/" ? 200 : 404);
      const me = await user();
      if (!me) return json({ ok: false, error: "Unauthorized" }, 401);

      if (is("POST", "/sync/backup")) {
        const b = await body(MAX_BACKUP);
        if (!b) return json({ ok: false, error: "Backup is too large or not valid" }, 413);
        const size = enc.encode(b.s).length;
        await db.prepare(
          "INSERT INTO backups (user_id, data_json, size_bytes, updated_at) VALUES (?, ?, ?, ?) ON CONFLICT(user_id) DO UPDATE SET data_json = excluded.data_json, size_bytes = excluded.size_bytes, updated_at = excluded.updated_at"
        ).bind(me.uid, b.s, size, now).run();
        return json({ ok: true, size_bytes: size, updated_at: now, ...(await renew(me)) });
      }

      if (is("GET", "/sync/restore")) {
        const r = await db.prepare("SELECT data_json, size_bytes, updated_at FROM backups WHERE user_id = ?").bind(me.uid).first();
        return json({ ok: true, data: r ? JSON.parse(r.data_json) : null, size_bytes: r ? r.size_bytes : 0, updated_at: r ? r.updated_at : null, ...(await renew(me)) });
      }

      if (is("POST", "/profile/avatar")) {
        const b = await body(MAX_AVATAR);
        if (!b) return json({ ok: false, error: "Picture is too large" }, 413);
        const pic = b.o.avatar_base64, name = b.o.display_name;
        if (pic && !/^data:image\/(jpeg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(String(pic))) return json({ ok: false, error: "Not a picture" }, 400);
        await db.prepare("UPDATE users SET display_name = COALESCE(?, display_name), avatar_base64 = COALESCE(?, avatar_base64) WHERE id = ?")
          .bind(name ? String(name).slice(0, 80) : null, pic || null, me.uid).run();
        return json({ ok: true });
      }

      if (is("POST", "/sync/schedule")) {
        const b = await body(200);
        const s = b && b.o.schedule;
        if (!["off", "daily", "weekly", "monthly"].includes(s)) return json({ ok: false, error: "Unknown schedule" }, 400);
        await db.prepare("UPDATE users SET schedule = ? WHERE id = ?").bind(s, me.uid).run();
        return json({ ok: true, schedule: s });
      }

      if (is("POST", "/account/password")) {
        const b = await body(2000), word = String((b && b.o.password) || "");
        if (word.length < MIN_PASSWORD || word.length > 200) return json({ ok: false, error: "Use at least 8 characters", code: "short_password" }, 400);
        await db.prepare("UPDATE users SET pin_hash = ?, auth_type = 'pin' WHERE id = ?").bind(await seal(word), me.uid).run();
        await signOutOthers(db, me.uid, now);
        return json({ ok: true, token: await token(me.uid) });
      }

      if (is("POST", "/account/recovery")) return json({ ok: true, recovery: await newCode(db, secret, me.uid) });
      return json({ ok: false, error: "Method not allowed" }, 405);
    } catch (e) {
      console.error(e);
      return json({ ok: false, error: "Server error" }, 500);
    }
  },
};
