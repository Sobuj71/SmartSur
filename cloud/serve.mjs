// পরীক্ষার server: worker.js + SQLite ফাইল। node cloud/serve.mjs <db> ; আসল server-এর সাথে কোনো যোগ নেই।
import { createServer } from "node:http";
import { DatabaseSync } from "node:sqlite";
import { readFileSync, writeFileSync, mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
const f = join(mkdtempSync(join(tmpdir(), "w-")), "w.mjs");
writeFileSync(f, readFileSync(new URL("./worker.js", import.meta.url)));
const w = (await import(f)).default;
const sql = new DatabaseSync(process.argv[2]);
const stmt = (q, a = []) => ({ bind: (...b) => stmt(q, b), first: async () => sql.prepare(q).get(...a) ?? null, run: async () => sql.prepare(q).run(...a) });
const env = { DB: { prepare: (q) => stmt(q), batch: async (l) => { for (const s of l) await s.run(); } } };
createServer(async (q, s) => {
  const parts = [];
  for await (const c of q) parts.push(c);
  const r = await w.fetch(new Request("http://x" + q.url, { method: q.method, headers: q.headers, body: parts.length ? Buffer.concat(parts) : undefined }), env);
  console.log(q.method, q.url, r.status);
  s.writeHead(r.status, { "Content-Type": "application/json" });
  s.end(await r.text());
}).listen(8787, "0.0.0.0", () => console.log("ready"));
