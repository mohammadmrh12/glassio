import test from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { Usage } from "../src/index.js";
import worker from "../src/index.js";

// The Durable Object's SQLite, played by node's own: the real queries run.
function fakeSql() {
  const db = new DatabaseSync(":memory:");
  return { exec: (q, ...a) => { const st = db.prepare(q); const rows = /^\s*select/i.test(q) ? st.all(...a) : (st.run(...a), []); return { toArray: () => rows }; } };
}
function env() {
  const u = new Usage({ storage: { sql: fakeSql() } }, {});
  return { u, env: { ADMIN_KEY: "k", USAGE: { idFromName: () => "all", get: () => ({ fetch: (url, init) => u.fetch(new Request(url, init)) }) } } };
}
const ping = (e, body, ip = "203.0.113.1", ua = "Glassio/5.5.0") =>
  worker.fetch(new Request("https://r/ping", { method: "POST", headers: { "User-Agent": ua, "CF-Connecting-IP": ip }, body: JSON.stringify(body) }), e);
const id = (n) => `00000000-0000-4000-8000-${String(n).padStart(12, "0")}`;
const stats = async (e) => (await worker.fetch(new Request("https://r/admin/stats", { headers: { Authorization: "Bearer k" } }), e)).json();

test("a TV counted once a day, its model named once", async () => {
  const { env: e } = env();
  for (let i = 0; i < 3; i++) assert.equal((await ping(e, { install: id(1), version: "5.5.0", build: "github", maker: "Google", model: "Google TV Streamer" })).status, 200);
  const s = await stats(e);
  assert.equal(s.today, 1); assert.equal(s.month, 1);
  assert.equal(s.models[0].model, "Google TV Streamer");
  assert.equal(s.versions[0].version, "5.5.0");
});

test("refused: not from Glassio, no install id, too big", async () => {
  const { env: e } = env();
  assert.equal((await ping(e, { install: id(1) }, "x", "curl/8")).status, 400);
  assert.equal((await ping(e, { install: "nope" })).status, 400);
  assert.equal((await ping(e, { install: id(1), model: "x".repeat(3000) })).status, 413);
  assert.equal((await stats(e)).today, 0);
});

test("made-up numbers from one address stop at the limit", async () => {
  const { env: e } = env();
  for (let i = 0; i < Usage.PER_ADDRESS + 10; i++) await ping(e, { install: id(100 + i), version: "5.5.0", maker: "x", model: "y" });
  assert.equal((await stats(e)).today, Usage.PER_ADDRESS);
  await ping(e, { install: id(999), version: "5.5.0", maker: "x", model: "y" }, "198.51.100.7");
  assert.equal((await stats(e)).today, Usage.PER_ADDRESS + 1);
});

test("the counts need the key", async () => {
  const { env: e } = env();
  assert.equal((await worker.fetch(new Request("https://r/admin/stats"), e)).status, 403);
});
