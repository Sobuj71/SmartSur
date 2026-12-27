// SmartSur ব্যাকআপ server (Cloudflare Workers + D1, binding: DB)।
// টেবিল ও গোপন চাবি নিজেই তৈরি হয়; এই ফাইলে কোনো গোপন কথা নেই।

const DAY = 86400000;
const TOKEN_LIFE = 60 * DAY;
const MAX_BACKUP = 1500000;   // D1-এর এক সারির সীমা ২ MB
const MAX_AVATAR = 200000;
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

async function setup(env, db) {
  await db.batch([
    db.prepare("CREATE TABLE IF NOT EXISTS users (id TEXT PRIMARY KEY, email TEXT UNIQUE NOT NULL, display_name TEXT, avatar_base64 TEXT, auth_type TEXT NOT NULL, pin_hash TEXT, created_at INTEGER NOT NULL, schedule TEXT DEFAULT 'weekly')"),
    db.prepare("CREATE TABLE IF NOT EXISTS backups (user_id TEXT PRIMARY KEY, data_json TEXT NOT NULL, size_bytes INTEGER NOT NULL, updated_at INTEGER NOT NULL)"),
    db.prepare("CREATE TABLE IF NOT EXISTS tries (who TEXT PRIMARY KEY, n INTEGER NOT NULL, until INTEGER NOT NULL)"),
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
        const p = pack({ uid, exp: now + TOKEN_LIFE });
        return p + "." + (await hmac(secret, "token:" + p));
      };
      const user = async () => {
        const [p, sig] = (request.headers.get("Authorization") || "").replace(/^Bearer /, "").split(".");
        if (!p || !sig || !same(sig, await hmac(secret, "token:" + p))) return null;
        const d = unpack(p);
        return d.exp > now ? d : null;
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

      if (is("POST", "/auth/pin")) {
        const b = await body(2000);
        const email = String((b && b.o.email) || "").trim().toLowerCase(), pin = String((b && b.o.pin) || "");
        if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email) || email.length > 200 || pin.length < 4 || pin.length > 64) {
          return json({ error: "Enter a valid email and PIN" }, 400);
        }
        const ip = "ip:" + (request.headers.get("CF-Connecting-IP") || "?");
        if ((await blocked(db, ip, IP_TRIES, now)) || (await blocked(db, "e:" + email, EMAIL_TRIES, now))) {
          return json({ error: "Too many tries. Wait 15 minutes.", code: "locked" }, 429);
        }
        const hash = "v2:" + (await hmac(secret, "pin:" + email + ":" + pin));
        let u = await db.prepare("SELECT * FROM users WHERE email = ?").bind(email).first();
        if (!u) {
          if (pin.length < 6) return json({ error: "Choose a PIN of at least 6 digits", code: "short_pin" }, 400);
          u = { id: crypto.randomUUID(), email };
          await db.prepare("INSERT INTO users (id, email, auth_type, pin_hash, created_at) VALUES (?, ?, 'pin', ?, ?)").bind(u.id, email, hash, now).run();
        } else {
          const old = String(u.pin_hash || "");
          const legacy = !old.startsWith("v2:");
          if (u.auth_type !== "pin" || !old || !same(old, legacy ? await sha256(email + ":" + pin) : hash)) {
            return json({ error: "Wrong email or PIN", code: "wrong_pin" }, 401);
          }
          if (legacy) await db.prepare("UPDATE users SET pin_hash = ? WHERE id = ?").bind(hash, u.id).run();
        }
        await db.prepare("DELETE FROM tries WHERE who = ? OR until < ?").bind("e:" + email, now - DAY).run();
        return json({ token: await token(u.id), email, user_id: u.id, display_name: u.display_name || null, avatar_base64: u.avatar_base64 || null, schedule: u.schedule || "weekly" });
      }

      const known = ["/sync/backup", "/sync/restore", "/profile/avatar", "/sync/schedule"];
      if (!known.includes(path)) return json({ status: "SmartSur Backup API running", version: 2 }, path === "/" ? 200 : 404);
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
      return json({ ok: false, error: "Method not allowed" }, 405);
    } catch (e) {
      console.error(e);
      return json({ ok: false, error: "Server error" }, 500);
    }
  },
};
