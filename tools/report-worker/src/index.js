// Glassio's report relay: takes a problem report from a TV and opens an issue for it (or adds to the issue of the
// same crash). The TV holds no GitHub key; this Worker holds a GitHub App's, in its secrets.
//
//   POST /report         the report as JSON (see check() in report.js)   →  { ok, number, url, added, fixed? }
//   POST /admin/fixed    { sig, version, note } with "Authorization: Bearer <ADMIN_KEY>": a problem fixed in a version
//   GET  /               "ok"
//   daily (cron)         a TV's issue with no new problem for 14 days is closed
//
// Glassio's own reports (auto) go one issue per TV: a new problem from it is a comment, the same one again only counts
// up in the issue's table. A person's reports stay one issue each (with the same crash added to its issue).
//
// Settings (wrangler secret put …): GH_APP_ID, GH_INSTALLATION_ID, GH_PRIVATE_KEY. In wrangler.toml: REPO, and the
// KV namespace LIMITS (counters and the crash → issue map). DRY_RUN=1 answers without touching GitHub (local tests).
import { check, title, body, labels, LIMITS, day, deviceTitle, deviceBody, withTable, problemsOf, newer } from "./report.js";
import { github } from "./github.js";

const json = (status, data) => new Response(JSON.stringify(data), { status, headers: { "Content-Type": "application/json", "Cache-Control": "no-store" } });

async function sha(text) {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(d)].map((b) => b.toString(16).padStart(2, "0")).join("").slice(0, 24);
}

/** Counts one more under [key] today; false when that passes [max]. (KV is not exact under a burst: good enough here.) */
async function allow(env, key, max) {
  const k = `n:${day()}:${key}`;
  const n = parseInt((await env.LIMITS.get(k)) || "0", 10);
  if (n >= max) return false;
  await env.LIMITS.put(k, String(n + 1), { expirationTtl: 2 * 24 * 3600 });
  return true;
}

async function report(request, env) {
  const length = parseInt(request.headers.get("Content-Length") || "0", 10);
  if (length > LIMITS.bodyBytes) return json(413, { ok: false, error: "The report is too big" });
  const text = await request.text();
  if (!text.trim()) return json(400, { ok: false, error: "Empty report" });
  if (new TextEncoder().encode(text).length > LIMITS.bodyBytes) return json(413, { ok: false, error: "The report is too big" });
  let raw; try { raw = JSON.parse(text); } catch { return json(400, { ok: false, error: "Not a report" }); }
  const r = check(raw, request.headers.get("User-Agent"));
  if (r.error) return json(400, { ok: false, error: r.error });

  // The address is only ever kept as a hash, for a day, to count.
  const address = await sha("a:" + (request.headers.get("CF-Connecting-IP") || "?"));
  const install = await sha("i:" + r.install);
  // The same words from the same TV twice in ten minutes: a second press of Send.
  // (The problem itself in it too: two different problems with the same words were taken for one.)
  const twin = `dup:${await sha(install + r.description + r.signature + JSON.stringify(r.items || []) + r.crash.slice(0, 400))}`;
  const before = await env.LIMITS.get(twin);
  if (before) return json(200, { ok: true, ...JSON.parse(before), added: false });
  if (!(await allow(env, `i:${install}`, LIMITS.perInstallPerDay))) return json(429, { ok: false, error: "Too many reports from this TV today" });
  if (!(await allow(env, `a:${address}`, LIMITS.perAddressPerDay))) return json(429, { ok: false, error: "Too many reports today" });
  if (!(await allow(env, "all", LIMITS.allPerDay))) return json(429, { ok: false, error: "Too many reports today" });

  // (Automatic reports are no longer taken, his ask 2026-12-05: an older Glassio still sends them; answered "ok" so it
  // doesn't try again, and nothing is opened or kept.)
  if (r.auto && !r.test) return json(200, { ok: true, number: 0, url: "", added: false, ignored: true });
  if (env.DRY_RUN === "1") return json(200, { ok: true, number: 0, url: "dry-run", added: false, title: r.auto ? deviceTitle(r) : title(r), labels: labels(r), body: body(r) });

  // Glassio's own reports: the TV's one issue.
  if (r.auto && !r.test) {
    const out = await perTv(env, r, install);
    await env.LIMITS.put(twin, JSON.stringify(out), { expirationTtl: 600 });
    return json(200, { ok: true, ...out });
  }

  // The same crash already has an open issue: this report goes under it.
  const sigKey = r.signature && !r.test ? `crash:${r.signature}` : "";
  const known = sigKey ? parseInt((await env.LIMITS.get(sigKey)) || "0", 10) : 0;
  if (known) {
    const issue = await github.get(env, known).catch(() => null);
    if (issue && issue.state === "open") {
      await github.comment(env, known, body(r, true));
      const out = { number: known, url: issue.html_url };
      await env.LIMITS.put(twin, JSON.stringify(out), { expirationTtl: 600 });
      return json(200, { ok: true, ...out, added: true });
    }
  }
  const issue = await github.open(env, title(r), body(r), labels(r));
  const out = { number: issue.number, url: issue.html_url };
  if (sigKey) await env.LIMITS.put(sigKey, String(issue.number), { expirationTtl: 180 * 24 * 3600 });
  await env.LIMITS.put(twin, JSON.stringify(out), { expirationTtl: 600 });
  return json(200, { ok: true, ...out, added: false });
}

/**
 * One TV's state (its issue's number and table), in a Durable Object of its own: reports from one TV are handled one at
 * a time there, so two that come together never open two issues or lose a count (KV is neither ordered nor locked).
 * The first time, what KV held for this TV is moved in.
 */
export class TvState {
  constructor(ctx, env) { this.ctx = ctx; this.env = env; this.gh = env.__gh || github; }
  async fetch(request) {
    // (One after another: each request waits for the one before it to finish. blockConcurrencyWhile alone let two that
    // came together both through, seen live: two issues for one TV.)
    const body = request.json();
    const run = async () => {
      const j = await body;
      try { return j.op === "fixed" ? await this.fixed(j) : await this.report(j.report, j.install); }
      catch (e) { return { error: (e && e.message) || "failed" }; }
    };
    const mine = (this.queue || Promise.resolve()).then(run, run);
    this.queue = mine.catch(() => {});
    const out = await mine;
    return Response.json(out, { status: out.error ? 502 : 200 });
  }
  async load(install) {
    const st = this.ctx.storage;
    let number = (await st.get("number")) || 0;
    let tab = (await st.get("tab")) || null;
    const head = (await st.get("head")) || null;
    if (!number && install) {
      const old = parseInt((await this.env.LIMITS.get(`dev:${install}`)) || "0", 10);
      if (old) { number = old; tab = JSON.parse((await this.env.LIMITS.get(`tab:${old}`)) || "{}"); }
    }
    return { number, tab: tab || {}, head };
  }
  /** The issue's text made again from what is kept here: never read back from GitHub (a new issue can read as missing). */
  async write(number, tab, head, reopen = true) {
    const text = head ? deviceBody(head.r, tab, head.first) : null;
    const state = reopen ? { state: "open" } : {};
    try {
      if (text) await this.gh.update(this.env, number, { body: text, ...state });
      else { const issue = await this.gh.get(this.env, number); await this.gh.update(this.env, number, { body: withTable(issue.body || "", tab), ...state }); }
      return true;
    } catch (e) {
      // (GitHub can call an issue made seconds ago missing: within ten minutes of making it that is a delay, not a deletion.)
      // (Any other refusal of the issue itself (locked 403, 410, 422): gone for this TV, a new one opens; never an hourly
      // retry for ever. A 429 or a server's 5xx is passing: thrown, the report comes again.)
      if (/HTTP (404|410)/.test(e.message)) return !!(head && head.at && Date.now() - head.at < 10 * 60 * 1000);
      if (/HTTP 4\d\d/.test(e.message) && !/HTTP 429/.test(e.message)) return false;
      throw e;
    }
  }

  async report(r, install) {
    this.install = install;
    const env = this.env, now = day();
    const items = problemsOf(r, (await sha(r.auto + "|" + r.description)).slice(0, 12));
    let { number, tab, head } = await this.load(install);
    const fresh = items.filter((i) => !tab[i.sig]);
    for (const i of items) {
      const p = tab[i.sig] || { title: i.title, kind: i.kind, count: 0, first: now };
      p.count += i.count; p.last = now; p.version = r.version.split(" ")[0]; p.title = p.title || i.title;
      const fixed = await env.LIMITS.get(`fixed:${i.sig}`);
      if (fixed) p.fixed = fixed;
      tab[i.sig] = p;
    }
    tab = trimTable(tab);
    // (The issue rewritten from here; only a 404 / 410 on it means it is gone and a new one opens. Any other failure
    // throws: the report comes again later, never a second issue.)
    let ok = number ? await this.write(number, tab, head) : false;
    // (The comment is extra: a refusal of it (a locked issue) never fails the report, the table already has it.)
    if (ok && fresh.length) await this.gh.comment(env, number, body(r, false)).catch((e) => { if (!/HTTP 4\d\d/.test(e.message) || /HTTP 429/.test(e.message)) throw e; });
    if (!ok) {
      if (number) { tab = {}; for (const i of items) tab[i.sig] = { title: i.title, kind: i.kind, count: i.count, first: now, last: now, version: r.version.split(" ")[0] }; }
      head = { r: { device: r.device, android: r.android, profile: r.profile }, first: body(r), at: Date.now() };
      const issue = await this.gh.open(env, deviceTitle(r), deviceBody(head.r, tab, head.first), labels(r));
      number = issue.number;
    }
    await this.ctx.storage.put({ number, tab, head });
    // (The live page's index: this TV's table, as it is now.)
    // (The user count and its live page were taken out, his ask, 2026-12-05: nothing is written there any more.)
    // Which TVs have a problem: told when it is fixed (rarely written: only a TV's new problems).
    // (One key per problem and TV, only ever written, listed by its prefix: no list read, changed and written back,
    // which two TVs at once would have overwritten.)
    for (const i of fresh) await env.LIMITS.put(`sigtv:${i.sig}:${install}`, "1", { expirationTtl: 365 * 24 * 3600 });
    // A newer Glassio fixes one of them: the TV says so.
    let fixed = "";
    for (const i of items) { const f = tab[i.sig] && tab[i.sig].fixed; if (f && newer(f, r.version) && (!fixed || newer(f, fixed))) fixed = f; }
    return { number, url: `https://github.com/${env.REPO}/issues/${number}`, added: !fresh.length, ...(fixed ? { fixed } : {}) };
  }

  /** A problem fixed: this TV's table says so and its issue is told, once. */
  async fixed(j) {
    const { number, tab, head } = await this.load("");
    if (!number || !tab[j.sig] || tab[j.sig].fixed === j.version) return { told: false };
    tab[j.sig].fixed = j.version;
    // (A fix said on the issue never opens a closed one.)
    const ok = await this.write(number, tab, head, false).catch(() => false);
    if (ok) await this.gh.comment(this.env, number, `**Fixed in Glassio ${j.version}**: ${String(j.note || tab[j.sig].title || "this problem").replace(/[@#`]/g, "").slice(0, 200)}. The TV is told the next time it reports it.`);
    await this.ctx.storage.put("tab", tab);
    return { told: ok };
  }
}

/** A table kept under GitHub's size for an issue: the 40 problems seen last. */
function trimTable(tab) {
  const e = Object.entries(tab);
  if (e.length <= 40) return tab;
  return Object.fromEntries(e.sort((a, b) => (b[1].last || "").localeCompare(a[1].last || "")).slice(0, 40));
}

const tvStub = (env, install) => env.TVS.get(env.TVS.idFromName(install));

/** The TV's issue, through its own Durable Object. */
async function perTv(env, r, install) {
  const res = await tvStub(env, install).fetch("https://tv/report", { method: "POST", body: JSON.stringify({ report: r, install }) });
  const out = await res.json();
  if (out.error) throw new Error(out.error);
  return out;
}

/**
 * A problem fixed in a version (from the triage tool): kept, and each TV that has it is told through its own state.
 * Twenty TVs a call at most (the plan's limit on requests a call makes): call again until `left` is 0.
 */
async function markFixed(request, env) {
  if (!env.ADMIN_KEY || request.headers.get("Authorization") !== `Bearer ${env.ADMIN_KEY}`) return json(403, { ok: false });
  const j = await request.json().catch(() => ({}));
  if (!/^[0-9a-f]{12}$/.test(j.sig || "") || !/^\d+\.\d+\.\d+$/.test(j.version || "")) return json(400, { ok: false, error: "sig and version" });
  await env.LIMITS.put(`fixed:${j.sig}`, j.version, { expirationTtl: 365 * 24 * 3600 });
  // (Every page of the list: more than a thousand TVs with one problem are all told, a call at a time.)
  const tvs = [];
  for (let cursor, n = 0; n < 10; n++) {
    const page = await env.LIMITS.list({ prefix: `sigtv:${j.sig}:`, limit: 1000, cursor });
    tvs.push(...(page.keys || []).map((k) => k.name.split(":").pop()));
    if (page.list_complete || !page.cursor) break;
    cursor = page.cursor;
  }
  const doneKey = `told:${j.sig}:${j.version}`;
  const done = new Set(JSON.parse((await env.LIMITS.get(doneKey)) || "[]"));
  const todo = tvs.filter((t) => !done.has(t)).slice(0, 20);
  let told = 0;
  for (const t of todo) {
    // (Counted as told only when the TV's state answered: a failure is tried again at the next call.)
    const res = await tvStub(env, t).fetch("https://tv/fixed", { method: "POST", body: JSON.stringify({ op: "fixed", sig: j.sig, version: j.version, note: j.note || "" }) }).catch(() => null);
    if (res && res.ok) { done.add(t); told++; }
  }
  await env.LIMITS.put(doneKey, JSON.stringify([...done]), { expirationTtl: 90 * 24 * 3600 });
  return json(200, { ok: true, told, left: tvs.filter((t) => !done.has(t)).length });
}

/**
 * Daily: a TV's issue (the ones with a table, never a person's report or an old one-problem report) with nothing new for
 * 14 days is closed; it opens again by itself when one comes. Twenty a day at most.
 */
async function closeQuiet(env) {
  const before = day(Date.now() - 14 * 24 * 3600 * 1000);
  const quiet = (await github.stale(env, "auto-error", before)).filter((i) => (i.body || "").includes("<!-- table -->")).slice(0, 20);
  for (const i of quiet) {
    await github.comment(env, i.number, "No new problem from this TV for 14 days: closed. It opens again by itself if one comes.");
    await github.update(env, i.number, { state: "closed", state_reason: "completed" });
  }
}

/**
 * How many TVs use Glassio (the GitHub build counts itself once a day; his ask). One Durable Object with SQLite holds a
 * row per TV and day: the TV's hashed id, the version, the build, the TV's maker and model, the country Cloudflare
 * gives (never the address). Rows older than 120 days go.
 */
export class Usage {
  constructor(ctx, env) {
    this.ctx = ctx; this.env = env; this.sql = ctx.storage.sql;
    this.sql.exec(`CREATE TABLE IF NOT EXISTS seen (day TEXT, tv TEXT, version TEXT, build TEXT, model TEXT, country TEXT, PRIMARY KEY (day, tv))`);
    // (New TVs a network address brings in a day, kept as a hash with the day: made-up numbers can't fill the count.)
    this.sql.exec(`CREATE TABLE IF NOT EXISTS hits (day TEXT, addr TEXT, n INTEGER, PRIMARY KEY (day, addr))`);
    // (Every TV's problems in one place for the live page: each TV's object sends its rows here.)
    this.sql.exec(`CREATE TABLE IF NOT EXISTS problems (tv TEXT, sig TEXT, kind TEXT, title TEXT, count INTEGER, first TEXT, last TEXT, version TEXT, fixed TEXT, issue INTEGER, model TEXT, PRIMARY KEY (tv, sig))`);
    // (Wrong passwords to the page, per address and day.)
    this.sql.exec(`CREATE TABLE IF NOT EXISTS tries (day TEXT, addr TEXT, n INTEGER, PRIMARY KEY (day, addr))`);
  }
  /** At most [PER_ADDRESS] new TVs from one address a day, and [PER_DAY] TVs in all: false when past them. */
  allow(today, addr, tv) {
    if (this.sql.exec(`SELECT 1 FROM seen WHERE day = ? AND tv = ?`, today, tv).toArray().length) return true;
    const n = (this.sql.exec(`SELECT n FROM hits WHERE day = ? AND addr = ?`, today, addr).toArray()[0] || {}).n || 0;
    if (n >= Usage.PER_ADDRESS) return false;
    if ((this.sql.exec(`SELECT COUNT(*) AS c FROM seen WHERE day = ?`, today).toArray()[0] || {}).c >= Usage.PER_DAY) return false;
    this.sql.exec(`INSERT OR REPLACE INTO hits (day, addr, n) VALUES (?, ?, ?)`, today, addr, n + 1);
    return true;
  }
  async fetch(request) {
    const url = new URL(request.url);
    if (url.pathname === "/ping") {
      const j = await request.json();
      const today = day();
      if (!this.allow(today, j.addr || "?", j.tv)) return Response.json({ ok: true, counted: false });
      this.sql.exec(`INSERT OR REPLACE INTO seen (day, tv, version, build, model, country) VALUES (?, ?, ?, ?, ?, ?)`, today, j.tv, j.version, j.build, j.model, j.country);
      if (Math.random() < 0.02) {
        this.sql.exec(`DELETE FROM seen WHERE day < ?`, day(Date.now() - 120 * 24 * 3600 * 1000));
        this.sql.exec(`DELETE FROM hits WHERE day < ?`, today);
      }
      return Response.json({ ok: true });
    }
    if (url.pathname === "/problems") {
      const j = await request.json();
      // (A fix marked here stays when the TV's table, not told yet, comes back without it: it went back to open.)
      for (const r of j.rows || []) this.sql.exec(`INSERT INTO problems (tv, sig, kind, title, count, first, last, version, fixed, issue, model) VALUES (?,?,?,?,?,?,?,?,?,?,?)
        ON CONFLICT (tv, sig) DO UPDATE SET kind = excluded.kind, title = excluded.title, count = excluded.count, first = excluded.first, last = excluded.last,
        version = excluded.version, fixed = COALESCE(NULLIF(excluded.fixed, ''), problems.fixed), issue = excluded.issue, model = excluded.model`,
        j.tv, r.sig, r.kind || "", r.title || "", r.count || 0, r.first || "", r.last || "", r.version || "", r.fixed || "", j.issue || 0, j.model || "");
      if (Math.random() < 0.02) this.sql.exec(`DELETE FROM problems WHERE last < ?`, day(Date.now() - 120 * 24 * 3600 * 1000));
      return Response.json({ ok: true });
    }
    if (url.pathname === "/fixed") {
      const j = await request.json();
      this.sql.exec(`UPDATE problems SET fixed = ? WHERE sig = ?`, j.version, j.sig);
      return Response.json({ ok: true });
    }
    if (url.pathname === "/tries") {
      // Every try counted before the password is looked at, in one step (read then add in two calls let many tries at
      // once all read a count under the limit), for the address and for all of them together; old days dropped.
      const j = await request.json();
      const add = (a) => this.sql.exec(`INSERT INTO tries (day, addr, n) VALUES (?, ?, 1) ON CONFLICT (day, addr) DO UPDATE SET n = n + 1 RETURNING n`, day(), a).toArray()[0].n;
      const n = add(j.addr), all = add("*");
      this.sql.exec(`DELETE FROM tries WHERE day < ?`, day());
      return Response.json({ n, all });
    }
    if (url.pathname === "/board") {
      // The live page's problems: each one with how many TVs and times, when last, and whether it is fixed.
      const since = day(Date.now() - 30 * 24 * 3600 * 1000);
      const rows = this.sql.exec(`SELECT sig, kind, MAX(title) AS title, COUNT(*) AS tvs, SUM(count) AS times, MAX(last) AS last, MAX(fixed) AS fixed, MAX(version) AS version
        FROM problems WHERE last >= ? GROUP BY sig ORDER BY (MAX(fixed) != '') , tvs DESC, times DESC LIMIT 100`, since).toArray();
      return Response.json({ problems: rows });
    }
    // (Test rows, version ending in "-test", removed on asking.)
    if (url.searchParams.get("drop_test") === "1") this.sql.exec(`DELETE FROM seen WHERE version LIKE '%-test'`);
    // The counts (only through the admin key, from the Worker).
    const d = (n) => day(Date.now() - n * 24 * 3600 * 1000);
    const one = (q, ...a) => this.sql.exec(q, ...a).toArray()[0] || {};
    const all = (q, ...a) => this.sql.exec(q, ...a).toArray();
    const since30 = d(29);
    return Response.json({
      today: one(`SELECT COUNT(*) AS n FROM seen WHERE day = ?`, day()).n || 0,
      week: one(`SELECT COUNT(DISTINCT tv) AS n FROM seen WHERE day >= ?`, d(6)).n || 0,
      month: one(`SELECT COUNT(DISTINCT tv) AS n FROM seen WHERE day >= ?`, since30).n || 0,
      days: all(`SELECT day, COUNT(*) AS tvs FROM seen WHERE day >= ? GROUP BY day ORDER BY day`, since30),
      // (Each TV once, as it was last seen in the 30 days.)
      versions: all(`SELECT version, COUNT(*) AS tvs FROM (SELECT tv, version, MAX(day) FROM seen WHERE day >= ? GROUP BY tv) GROUP BY version ORDER BY tvs DESC LIMIT 15`, since30),
      models: all(`SELECT model, COUNT(*) AS tvs FROM (SELECT tv, model, MAX(day) FROM seen WHERE day >= ? GROUP BY tv) GROUP BY model ORDER BY tvs DESC LIMIT 15`, since30),
      countries: all(`SELECT country, COUNT(*) AS tvs FROM (SELECT tv, country, MAX(day) FROM seen WHERE day >= ? GROUP BY tv) GROUP BY country ORDER BY tvs DESC LIMIT 15`, since30),
    });
  }
}

Usage.PER_ADDRESS = 20;
Usage.PER_DAY = 50000;


export default {
  async scheduled(event, env, ctx) { ctx.waitUntil(closeQuiet(env).catch((e) => console.log("close quiet failed:", e && e.message))); },
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/") return new Response("ok");
    if (request.method === "POST" && url.pathname === "/admin/fixed") {
      try { return await markFixed(request, env); } catch (e) { return json(502, { ok: false, error: e && e.message }); }
    }
    if (request.method !== "POST" || url.pathname !== "/report") return json(404, { ok: false, error: "Not found" });
    try { return await report(request, env); }
    catch (e) { console.log("report failed:", e && e.message); return json(502, { ok: false, error: "Couldn't open the issue" }); }
  },
};
