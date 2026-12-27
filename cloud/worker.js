export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const cors = {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, Authorization",
    };

    if (request.method === "OPTIONS") {
      return new Response(null, { headers: cors });
    }

    const json = (data, status = 200) =>
      new Response(JSON.stringify(data), {
        status,
        headers: { "Content-Type": "application/json", ...cors },
      });

    async function sha256(text) {
      const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
      return Array.from(new Uint8Array(buf)).map(b => b.toString(16).padStart(2, "0")).join("");
    }

    async function makeToken(userId, email, secret) {
      const payload = btoa(JSON.stringify({ uid: userId, email, exp: Date.now() + 30 * 86400_000 }));
      const sig = await sha256(payload + "." + (secret || "smartsur-default-secret"));
      return payload + "." + sig;
    }

    async function verifyToken(authHeader, secret) {
      if (!authHeader || !authHeader.startsWith("Bearer ")) return null;
      const token = authHeader.slice(7);
      const [payload, sig] = token.split(".");
      if (!payload || !sig) return null;
      const expected = await sha256(payload + "." + (secret || "smartsur-default-secret"));
      if (sig !== expected) return null;
      const data = JSON.parse(atob(payload));
      return data.exp > Date.now() ? data : null;
    }

    try {
      // 1. Google Login / Auto-Register
      if (url.pathname === "/auth/google" && request.method === "POST") {
        const { id_token } = await request.json();
        if (!id_token) return json({ error: "Missing id_token" }, 400);

        const gRes = await fetch(`https://oauth2.googleapis.com/tokeninfo?id_token=${encodeURIComponent(id_token)}`);
        if (!gRes.ok) return json({ error: "Invalid Google token" }, 401);
        const gData = await gRes.json();
        const email = (gData.email || "").toLowerCase();
        if (!email) return json({ error: "Email not found in token" }, 400);

        let user = await env.DB.prepare("SELECT * FROM users WHERE email = ?").bind(email).first();
        if (!user) {
          const uid = crypto.randomUUID();
          await env.DB.prepare(
            "INSERT INTO users (id, email, auth_type, pin_hash, created_at) VALUES (?, ?, 'google', NULL, ?)"
          ).bind(uid, email, Date.now()).run();
          user = { id: uid, email, auth_type: "google" };
        }
        const token = await makeToken(user.id, user.email, env.TOKEN_SECRET);
        return json({ token, email: user.email, user_id: user.id, display_name: user.display_name || null, avatar_base64: user.avatar_base64 || null, schedule: user.schedule || "weekly" });
      }

      // 2. Email + PIN Login / Auto-Register
      if (url.pathname === "/auth/pin" && request.method === "POST") {
        const { email, pin } = await request.json();
        const cleanEmail = (email || "").trim().toLowerCase();
        if (!cleanEmail || !pin || String(pin).length < 4) {
          return json({ error: "Valid email and 4+ digit PIN required" }, 400);
        }
        const pinHash = await sha256(cleanEmail + ":" + String(pin));
        let user = await env.DB.prepare("SELECT * FROM users WHERE email = ?").bind(cleanEmail).first();
        if (!user) {
          const uid = crypto.randomUUID();
          await env.DB.prepare(
            "INSERT INTO users (id, email, auth_type, pin_hash, created_at) VALUES (?, ?, 'pin', ?, ?)"
          ).bind(uid, cleanEmail, pinHash, Date.now()).run();
          user = { id: uid, email: cleanEmail, auth_type: "pin" };
        } else if (user.auth_type === "pin" && user.pin_hash !== pinHash) {
          return json({ error: "Wrong PIN" }, 401);
        }
        const token = await makeToken(user.id, user.email, env.TOKEN_SECRET);
        return json({ token, email: user.email, user_id: user.id, display_name: user.display_name || null, avatar_base64: user.avatar_base64 || null, schedule: user.schedule || "weekly" });
      }

      // 3. Save Backup
      if (url.pathname === "/sync/backup" && request.method === "POST") {
        const auth = await verifyToken(request.headers.get("Authorization"), env.TOKEN_SECRET);
        if (!auth) return json({ error: "Unauthorized" }, 401);

        const body = await request.text();
        const sizeBytes = new TextEncoder().encode(body).length;
        const now = Date.now();
        await env.DB.prepare(
          `INSERT INTO backups (user_id, data_json, size_bytes, updated_at)
           VALUES (?, ?, ?, ?)
           ON CONFLICT(user_id) DO UPDATE SET
             data_json = excluded.data_json,
             size_bytes = excluded.size_bytes,
             updated_at = excluded.updated_at`
        ).bind(auth.uid, body, sizeBytes, now).run();

        return json({ ok: true, size_bytes: sizeBytes, updated_at: now });
      }

      // 4. Restore Backup
      if (url.pathname === "/sync/restore" && request.method === "GET") {
        const auth = await verifyToken(request.headers.get("Authorization"), env.TOKEN_SECRET);
        if (!auth) return json({ error: "Unauthorized" }, 401);

        const row = await env.DB.prepare(
          "SELECT data_json, size_bytes, updated_at FROM backups WHERE user_id = ?"
        ).bind(auth.uid).first();

        if (!row) return json({ ok: true, data: null, updated_at: null });
        return json({
          ok: true,
          data: JSON.parse(row.data_json),
          size_bytes: row.size_bytes,
          updated_at: row.updated_at,
        });
      }

      return json({ status: "SmartSur Backup API running" });
    } catch (e) {
      return json({ error: e.message || "Server error" }, 500);
    }
  },
};
