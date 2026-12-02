// What a report must look like, and the issue made from it. No network here: these are tested with node.
import { scrub } from "./scrub.js";

export const LIMITS = {
  bodyBytes: 48 * 1024,
  description: [10, 500],
  log: 16000, crash: 4000, settings: 2000, line: 200,
  perInstallPerDay: 5, perAddressPerDay: 10, allPerDay: 150,
};

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** The report cleaned and cut to size, or { error } with what is wrong with it. */
export function check(raw, userAgent) {
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) return { error: "Not a report" };
  if (!/^Glassio\/\d+\.\d+/.test(userAgent || "")) return { error: "Not from Glassio" };
  const text = (v, max) => scrub(typeof v === "string" ? v : "").replace(/\r/g, "").slice(0, max).trim();
  const description = text(raw.description, LIMITS.description[1]);
  // Letters, not a row of dots or one key held down.
  const letters = description.replace(/[^\p{L}\p{N}]/gu, "");
  if (description.length < LIMITS.description[0] || letters.length < 6 || new Set(letters.toLowerCase()).size < 4) return { error: "Describe the problem in a few words" };
  const version = text(raw.version, 40);
  if (!/^\d+\.\d+\.\d+/.test(version)) return { error: "No version" };
  const install = typeof raw.install === "string" && UUID.test(raw.install) ? raw.install.toLowerCase() : "";
  if (!install) return { error: "No install id" };
  const signature = typeof raw.signature === "string" && /^[0-9a-f]{12}$/.test(raw.signature) ? raw.signature : "";
  // A day's problems in one report (Glassio 5.5+): each with its own signature, counted per TV here.
  const items = Array.isArray(raw.items) ? raw.items.slice(0, 12).map((i) => ({
    sig: typeof i?.sig === "string" && /^[0-9a-f]{12}$/.test(i.sig) ? i.sig : "",
    kind: AUTO.includes(i?.kind) ? i.kind : "",
    title: text(i?.title, 120).replace(/[`*_<>\[\]#@|]/g, ""),
    count: Math.max(1, Math.min(9999, parseInt(i?.count, 10) || 1)),
  })).filter((i) => i.sig && i.kind) : [];
  return {
    description, version, install, signature, items, test: raw.test === true,
    // Found by Glassio itself, without a crash (a stall, an ANR, memory, a video that fails again and again…).
    auto: typeof raw.auto === "string" && AUTO.includes(raw.auto) ? raw.auto : "",
    device: text(raw.device, LIMITS.line), android: text(raw.android, LIMITS.line), profile: text(raw.profile, LIMITS.line),
    settings: text(raw.settings, LIMITS.settings), log: text(raw.log, LIMITS.log), crash: text(raw.crash, LIMITS.crash),
  };
}

// A report can't close its own code block or call anyone: no fences, no @mentions, no issue references.
const quiet = (s) => s.replace(/```/g, "'''").replace(/@(?=[A-Za-z0-9])/g, "@\u200b").replace(/#(?=\d)/g, "#\u200b");
const block = (s) => "```text\n" + quiet(s) + "\n```";

/** The kinds of problem Glassio reports by itself (label "auto-error"). */
export const AUTO = ["stall", "anr", "native", "lowmem", "oom", "video", "repair", "safemode", "focus"];

export function title(r) {
  const first = r.description.split("\n")[0].replace(/[`*_<>\[\]#@]/g, "").trim().slice(0, 70);
  return (r.test ? "[test] " : r.auto ? "[TV auto] " : "[TV] ") + (first || "Problem report");
}

export function labels(r) { return r.test ? ["test", "report-from-tv"] : r.auto ? ["bug", "report-from-tv", "auto-error"] : ["bug", "report-from-tv"]; }

/** The issue's text. [again]: the same crash was already reported, so this goes under it as a comment. */
export function body(r, again = false) {
  const parts = [
    again ? (r.auto ? "**The same problem, found again on a TV**" : "**The same crash, reported again from a TV**")
      : r.auto ? `**Found by Glassio itself on a TV, no crash** (${r.auto})` : "**Reported from a TV** (Settings → About → Report a problem)",
    "> " + quiet(r.description).split("\n").join("\n> "),
    block([`Glassio ${r.version}`, r.device, r.android, r.profile].filter(Boolean).join("\n")),
  ];
  if (r.crash) parts.push("<details open><summary>" + (r.auto ? "What was found" : "Last crash") + "</summary>\n\n" + block(r.crash) + "\n</details>");
  if (!again && r.settings) parts.push("<details><summary>Settings</summary>\n\n" + block(r.settings) + "\n</details>");
  if (r.log) parts.push("<details><summary>Log</summary>\n\n" + block(r.log) + "\n</details>");
  if (r.signature) parts.push(`<!-- crash:${r.signature} -->`);
  return parts.join("\n\n");
}

export const day = (now = Date.now()) => new Date(now).toISOString().slice(0, 10);

/** One TV's issue (Glassio's own reports from it): its title, from the TV's make and model and its Android. */
export function deviceTitle(r) {
  const model = r.device.split("·")[0].replace(/[`*_<>\[\]#@]/g, "").trim().slice(0, 60) || "A TV";
  const android = (r.android.match(/Android [0-9.]+/) || [""])[0];
  return `[TV auto] ${model}${android ? " · " + android : ""}`;
}

/** The problems a report carries: its items (a day's digest), else the one it is. */
export function problemsOf(r, fallbackSig) {
  if (r.items && r.items.length) return r.items;
  return [{ sig: r.signature || fallbackSig, kind: r.auto, title: r.description.split("\n")[0].replace(/^Found by Glassio itself: /, "").replace(/[`*_<>\[\]#@|]/g, "").slice(0, 120), count: 1 }];
}

/** The table at the top of a TV's issue: every problem seen from it, how often, when, on which version. */
export function table(tab) {
  const rows = Object.entries(tab).sort((a, b) => (b[1].last || "").localeCompare(a[1].last || ""));
  const lines = ["| Problem | Kind | Times | First | Last | Version |", "|---|---|---:|---|---|---|"];
  for (const [sig, p] of rows) lines.push(`| ${quiet(p.title || sig)} | ${p.kind} | ${p.count} | ${p.first} | ${p.last} | ${quiet(p.version || "")}${p.fixed ? " · fixed in " + quiet(p.fixed) : ""} |`);
  return lines.join("\n");
}

/** A TV's issue: what it is, its table, the TV, and the first report's details below. */
export function deviceBody(r, tab, firstDetails) {
  return [
    "**Problems Glassio found by itself on one TV.** Each new problem from this TV is added below as a comment; the same problem again only counts up in the table. Closed by itself after 14 days without a new one.",
    "<!-- table -->\n" + table(tab) + "\n<!-- /table -->",
    block([r.device, r.android, r.profile].filter(Boolean).join("\n")),
    firstDetails,
  ].join("\n\n");
}

/** The issue's text with its table replaced (the rest kept as it was). */
export function withTable(text, tab) {
  const t = "<!-- table -->\n" + table(tab) + "\n<!-- /table -->";
  return /<!-- table -->[\s\S]*<!-- \/table -->/.test(text) ? text.replace(/<!-- table -->[\s\S]*<!-- \/table -->/, t) : t + "\n\n" + text;
}

/** "5.4.1" > "5.4.0 (103)": the first is newer. */
export function newer(a, b) {
  const p = (v) => (String(v).match(/\d+/g) || []).slice(0, 3).map(Number);
  const x = p(a), y = p(b);
  for (let i = 0; i < 3; i++) if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) > (y[i] || 0);
  return false;
}
