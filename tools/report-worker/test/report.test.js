import test from "node:test";
import assert from "node:assert/strict";
import { scrub } from "../src/scrub.js";
import { check, title, body, labels, LIMITS } from "../src/report.js";
import { keyBytes } from "../src/github.js";

const UA = "Glassio/4.0.0-beta1";
const ok = (over = {}) => ({ description: "The dock freezes after the screensaver", version: "4.0.0-beta1 (68)", install: "0f8fad5b-d9cb-469f-a165-70867728950e",
  device: "Google Streamer", android: "Android 14 (API 34)", profile: "profile 1 of 2", settings: "theme=water", log: "11-19 17:40:12 W x", crash: "", signature: "", ...over });

test("private things are removed", () => {
  const gone = (secret, text) => assert.ok(!scrub(text).includes(secret), `${secret} is still in: ${scrub(text)}`);
  gone("s3cret", "Camera rtsp://admin:s3cret@198.51.100.50:554/stream1 failed");
  gone("198.51.100.50", "Camera rtsp://admin:s3cret@198.51.100.50:554/stream1 failed");
  gone("hunter2", "GET https://bob:hunter2@example.com/x");
  for (const a of ["203.0.113.12", "10.20.30.40", "172.16.4.9", "8.8.4.4"]) gone(a, `Sync with ${a}:8765 failed`);
  gone("fe80::1c2d:3eff:fe4a:5b6c", "bound to fe80::1c2d:3eff:fe4a:5b6c%wlan0");
  gone("AA:BB:CC:11:22:33", "Bluetooth AA:BB:CC:11:22:33 disconnected");
  gone("someone.name+tv@example.com", "Nuvio account connected (someone.name+tv@example.com)");
  gone("abc123def", "Authorization: Bearer abc123def456");
  gone("tok_9f8e7d", "nuvioToken=tok_9f8e7d");
  gone("0123", "lockCode=0123");
  gone("p4ss", '{"password": "p4ss w0rd", "x": 1}');
  gone("abcdef0123456789abcdef0123456789", "tmdb abcdef0123456789abcdef0123456789 refused");
  gone("MyHomeWifi", 'connected, SSID="MyHomeWifi" rssi -50');
  gone("alex", "/Users/alex/work/x.kt");
  gone("livingroom-tv", "Hue bridge at livingroom-tv.local");
});

test("what a report is for stays readable, and scrubbing twice changes nothing", () => {
  const keep = "11-19 17:40:12 W Title link from JustWatch: IllegalStateException: HTTP 503 at com.glasslauncher.tv.data.PlatformLinks.find(PlatformLinks.kt:120)";
  assert.equal(scrub(keep), keep);
  assert.equal(scrub("theme=water_still  versionCode=68  memTier=2"), "theme=water_still  versionCode=68  memTier=2");
  const once = scrub("rtsp://a:b@10.0.0.2/x token=abc mail me@x.io");
  assert.equal(scrub(once), once);
});

test("only a real report from Glassio is taken", () => {
  assert.equal(check(ok(), UA).error, undefined);
  assert.ok(check(ok(), "curl/8").error);
  assert.ok(check(ok(), "").error);
  assert.ok(check(null, UA).error);
  assert.ok(check([], UA).error);
  assert.ok(check(ok({ description: "" }), UA).error);
  assert.ok(check(ok({ description: "   bad   " }), UA).error);
  assert.ok(check(ok({ description: "..........................." }), UA).error);
  assert.ok(check(ok({ description: "aaaaaaaaaaaaaaaaaaaaaaaa" }), UA).error);
  assert.ok(check(ok({ version: "latest" }), UA).error);
  assert.ok(check(ok({ install: "tv-1" }), UA).error);
  assert.equal(check(ok({ description: "مشكلة بالدوك بعد الشاشة الحافظة" }), UA).error, undefined);
});

test("a report is cut to size and cleaned again here", () => {
  const r = check(ok({ description: "x".repeat(40) + " abcdefgh " + "y".repeat(2000), log: "z ".repeat(40000), crash: "c ".repeat(9000),
    device: "TV at 198.51.100.9", signature: "not-a-signature", test: "yes" }), UA);
  assert.ok(r.description.length <= LIMITS.description[1]);
  assert.ok(r.log.length <= LIMITS.log && r.crash.length <= LIMITS.crash);
  assert.ok(!r.device.includes("198.51.100.9"));
  assert.equal(r.signature, "");
  assert.equal(r.test, false);
});

test("the issue can't call anyone or break out of its block", () => {
  const r = check(ok({ description: "Crash @mohammadmrh12 see #12\n```\n# Big title", log: "```\n@someone closes #3", crash: "java.lang.IllegalStateException: x", signature: "0123456789ab" }), UA);
  const b = body(r);
  assert.ok(!/@[A-Za-z0-9]/.test(b), b);
  assert.ok(!/#\d/.test(b));
  assert.equal((b.match(/```/g) || []).length % 2, 0);
  assert.equal((b.match(/```/g) || []).length, 8); // four blocks: about, crash, settings, log
  assert.ok(b.includes("<!-- crash:0123456789ab -->"));
  assert.ok(title(r).startsWith("[TV] Crash"));
  assert.ok(!/[`#@\[\]]/.test(title(r).slice(4)));
  assert.deepEqual(labels(r), ["bug", "report-from-tv"]);
  assert.deepEqual(labels({ ...r, test: true }), ["test", "report-from-tv"]);
  assert.ok(title({ ...r, test: true }).startsWith("[test] "));
  assert.ok(body(r, true).startsWith("**The same crash"));
});

test("GitHub's PKCS#1 key is wrapped as PKCS#8", async () => {
  const { generateKeyPairSync } = await import("node:crypto");
  const { privateKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
  const pkcs1 = privateKey.export({ type: "pkcs1", format: "pem" });
  const pkcs8 = privateKey.export({ type: "pkcs8", format: "der" });
  assert.deepEqual(Buffer.from(keyBytes(pkcs1)), pkcs8);
  const key = await crypto.subtle.importKey("pkcs8", keyBytes(pkcs1), { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  assert.equal(key.type, "private");
});

test("a problem Glassio found by itself gets its own label and title", () => {
  const ua = "Glassio/5.1.0 (Android 14)";
  const base = { description: "Found by Glassio itself: the screen stopped answering for 6 s", version: "5.1.0", install: "123e4567-e89b-42d3-a456-426614174000", signature: "0123456789ab" };
  const r = check({ ...base, auto: "stall" }, ua);
  assert.equal(r.auto, "stall");
  assert.deepEqual(labels(r), ["bug", "report-from-tv", "auto-error"]);
  assert.ok(title(r).startsWith("[TV auto] "));
  assert.ok(body(r).includes("Found by Glassio itself"));
  // An unknown kind is no kind.
  assert.equal(check({ ...base, auto: "<b>" }, ua).auto, "");
  assert.deepEqual(labels(check(base, ua)), ["bug", "report-from-tv"]);
});

test("a day's problems: items checked, one TV's issue and its table", async () => {
  const { deviceTitle, table, withTable, problemsOf, newer } = await import("../src/report.js");
  const r = check(ok({ auto: "stall", device: "Xiaomi MiTV-AESP0 · 1920×1080", android: "Android 9 (API 28)", description: "Found by Glassio itself: 2 problems: a; b",
    items: [{ sig: "0123456789ab", kind: "stall", title: "The screen stopped", count: 3 }, { sig: "bad", kind: "stall", title: "x" }, { sig: "ba9876543210", kind: "nope", title: "y" }] }), UA);
  assert.equal(r.items.length, 1);
  assert.equal(r.items[0].count, 3);
  assert.equal(deviceTitle(r), "[TV auto] Xiaomi MiTV-AESP0 · Android 9");
  assert.equal(problemsOf(r, "ffffffffffff").length, 1);
  const one = check(ok({ auto: "anr", description: "Found by Glassio itself: Glassio didn't answer" }), UA);
  assert.equal(problemsOf(one, "ffffffffffff")[0].sig, "ffffffffffff");
  assert.equal(problemsOf(one, "ffffffffffff")[0].title, "Glassio didn't answer");
  const tab = { "0123456789ab": { title: "The screen | stopped", kind: "stall", count: 4, first: "2026-12-01", last: "2026-12-02", version: "5.5.0" } };
  assert.match(table(tab), /\| 4 \|/);
  const text = "intro\n\n<!-- table -->\nold\n<!-- /table -->\n\nrest";
  const out = withTable(text, tab);
  assert.ok(out.startsWith("intro") && out.endsWith("rest") && !out.includes("old"));
  assert.ok(newer("5.4.1", "5.4.0 (103)") && !newer("5.4.0", "5.4.0 (103)") && newer("5.10.0", "5.9.9"));
});
