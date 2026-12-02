import test from "node:test";
import assert from "node:assert/strict";
import { TvState } from "../src/index.js";

// A Durable Object's storage, KV and GitHub, made up: the relay's per-TV logic run without any network.
function fakeStorage() {
  const m = new Map();
  return { get: async (k) => m.get(k), put: async (k, v) => { if (typeof k === "object") for (const [a, b] of Object.entries(k)) m.set(a, b); else m.set(k, v); }, m };
}
function fakeKV() { const m = new Map(); return { get: async (k) => m.get(k) ?? null, put: async (k, v) => { m.set(k, v); }, m }; }
function fakeGitHub({ lagMs = 0 } = {}) {
  const issues = new Map(); let next = 1; const log = [];
  const wait = (ms) => new Promise((r) => setTimeout(r, ms));
  return {
    issues, log,
    open: async (env, title, body) => { await wait(5); const n = next++; issues.set(n, { number: n, title, body, state: "open", comments: [], made: Date.now() }); log.push(["open", n]); return { number: n, html_url: "u" }; },
    update: async (env, n, f) => {
      await wait(5);
      const i = issues.get(n);
      if (!i || i.deleted || Date.now() - i.made < lagMs) throw new Error(`GitHub PATCH /issues/${n}: HTTP 404`);
      Object.assign(i, f); log.push(["update", n]); return i;
    },
    comment: async (env, n, body) => { await wait(5); const i = issues.get(n); if (!i || i.deleted) throw new Error("HTTP 404"); i.comments.push(body); log.push(["comment", n]); return {}; },
    get: async (env, n) => { const i = issues.get(n); if (!i || i.deleted) throw new Error(`GitHub GET /issues/${n}: HTTP 404`); return i; },
  };
}
const report = (sig, extra = {}) => ({ description: "Found by Glassio itself: test", version: "5.5.0 (104)", install: "x", device: "Test TV · 1920×1080",
  android: "Android 12 (API 31)", profile: "p", settings: "s", log: "l", crash: "c", signature: "", auto: "stall", test: false,
  items: [{ sig, kind: "stall", title: "Problem " + sig.slice(0, 3), count: 1 }], ...extra });
function tv(gh) {
  const env = { LIMITS: fakeKV(), REPO: "o/r", __gh: gh };
  const o = new TvState({ storage: fakeStorage() }, env);
  const send = (r) => o.fetch(new Request("https://tv/report", { method: "POST", body: JSON.stringify({ report: r, install: "hash1" }) })).then((x) => x.json());
  return { o, env, send };
}

test("three reports at the same moment: one issue, every problem counted", async () => {
  // (GitHub calling a new issue missing for its first 30 ms, as it did live.)
  const gh = fakeGitHub({ lagMs: 30 }); const { send, o } = tv(gh);
  const out = await Promise.all([send(report("aaaaaaaaaaa1")), send(report("bbbbbbbbbbb2")), send(report("ccccccccccc3"))]);
  assert.equal(new Set(out.map((o) => o.number)).size, 1);
  assert.equal(gh.log.filter((l) => l[0] === "open").length, 1);
  assert.deepEqual(Object.keys(await o.ctx.storage.get("tab")).sort(), ["aaaaaaaaaaa1", "bbbbbbbbbbb2", "ccccccccccc3"]);
  // (Another report once GitHub knows the issue: its table has all three.)
  await new Promise((r) => setTimeout(r, 40));
  await send(report("aaaaaaaaaaa1"));
  const issue = gh.issues.get(out[0].number);
  for (const t of ["Problem aaa", "Problem bbb", "Problem ccc"]) assert.ok(issue.body.includes(t), t);
  assert.equal(out[0].url, `https://github.com/o/r/issues/${out[0].number}`);
});

test("the same problem again: counted up, no new comment", async () => {
  const gh = fakeGitHub(); const { send, o } = tv(gh);
  await send(report("aaaaaaaaaaa1")); await send(report("aaaaaaaaaaa1")); await send(report("aaaaaaaaaaa1"));
  const n = [...gh.issues.keys()][0];
  assert.equal(gh.issues.get(n).comments.length, 0);
  assert.equal((await o.ctx.storage.get("tab")).aaaaaaaaaaa1.count, 3);
  assert.match(gh.issues.get(n).body, /\| 3 \|/);
});

test("the issue deleted by the owner: a new one opens (after the first minutes)", async () => {
  const gh = fakeGitHub(); const { send, o } = tv(gh);
  const first = await send(report("aaaaaaaaaaa1"));
  gh.issues.get(first.number).deleted = true;
  const head = await o.ctx.storage.get("head"); head.at = Date.now() - 11 * 60 * 1000; await o.ctx.storage.put("head", head);
  const second = await send(report("bbbbbbbbbbb2"));
  assert.notEqual(second.number, first.number);
  assert.equal(gh.log.filter((l) => l[0] === "open").length, 2);
});

test("GitHub failing (not a 404): the report fails, no second issue", async () => {
  const gh = fakeGitHub(); const { send } = tv(gh);
  await send(report("aaaaaaaaaaa1"));
  const realUpdate = gh.update; gh.update = async () => { throw new Error("GitHub PATCH /issues/1: HTTP 502"); };
  const out = await send(report("bbbbbbbbbbb2"));
  assert.ok(out.error);
  gh.update = realUpdate;
  assert.equal(gh.log.filter((l) => l[0] === "open").length, 1);
});

test("fixed: the row says so, one comment, never twice, a closed issue stays closed", async () => {
  const gh = fakeGitHub(); const { send, o } = tv(gh);
  const first = await send(report("aaaaaaaaaaa1"));
  gh.issues.get(first.number).state = "closed";
  const fx = (v) => o.fetch(new Request("https://tv/fixed", { method: "POST", body: JSON.stringify({ op: "fixed", sig: "aaaaaaaaaaa1", version: v }) })).then((x) => x.json());
  assert.equal((await fx("5.5.1")).told, true);
  assert.equal((await fx("5.5.1")).told, false);
  const i = gh.issues.get(first.number);
  assert.equal(i.state, "closed");
  assert.equal(i.comments.length, 1);
  assert.match(i.body, /fixed in 5\.5\.1/);
});

test("a report from an older Glassio of a problem fixed later: the TV is told", async () => {
  const gh = fakeGitHub(); const { send, env } = tv(gh);
  await env.LIMITS.put("fixed:aaaaaaaaaaa1", "5.5.1");
  const out = await send(report("aaaaaaaaaaa1"));
  assert.equal(out.fixed, "5.5.1");
  const newer = await send(report("aaaaaaaaaaa1", { version: "5.5.1 (105)" }));
  assert.equal(newer.fixed, undefined);
});

test("the table keeps the last 40 problems", async () => {
  const gh = fakeGitHub(); const { send, o } = tv(gh);
  for (let i = 0; i < 45; i++) await send(report(i.toString(16).padStart(12, "a")));
  assert.equal(Object.keys(await o.ctx.storage.get("tab")).length, 40);
});

test("an issue GitHub refuses (locked): a new one opens, no retry for ever", async () => {
  const gh = fakeGitHub(); const { send, o } = tv(gh);
  const first = await send(report("aaaaaaaaaaa1"));
  const head = await o.ctx.storage.get("head"); head.at = Date.now() - 11 * 60 * 1000; await o.ctx.storage.put("head", head);
  const realUpdate = gh.update; gh.update = async (env, n, f) => { if (n === first.number) throw new Error(`GitHub PATCH /issues/${n}: HTTP 403`); return realUpdate(env, n, f); };
  const second = await send(report("bbbbbbbbbbb2"));
  assert.ok(!second.error);
  assert.notEqual(second.number, first.number);
});
