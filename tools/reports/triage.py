#!/usr/bin/env python3
"""
Sorts the problem reports Glassio sends by itself (issues labelled auto-error, and their comments) into problems.

Every report's stack is read back with the mapping file of its own version (build/mappings/<version>.txt, kept at each
release), so the same problem from different TVs comes together under one name. The problems are ranked by how many TVs
have them. Writes build/reports/triage.md (to read) and build/reports/triage.json (for the dashboard).

    tools/reports/triage.py [--days 30]
    tools/reports/triage.py fixed <signature> <version> [note]   # tell the relay a problem is fixed in a version

Needs `gh` signed in. The relay's admin key (for `fixed`) is REPORT_ADMIN_KEY in local.properties.
"""
import json, os, re, subprocess, sys, datetime, collections, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
REPO = "mohammadmrh12/glassio"
SYSTEM = ("android.", "java.", "javax.", "dalvik.", "libcore.", "sun.", "com.android.", "kotlin.", "kotlinx.", "jdk.", "amazon.", "com.[local")


def gh(*args):
    # (--slurp: every page as one list of pages, never pages printed back to back.)
    pages = json.loads(subprocess.run(["gh", "api", "--paginate", "--slurp", *args], capture_output=True, text=True, check=True).stdout or "[]")
    return [x for page in pages for x in (page if isinstance(page, list) else [page])]


_maps = {}
def mapping(version):
    """Obfuscated class -> (original class, {obfuscated method -> original method})."""
    if version in _maps: return _maps[version]
    path = os.path.join(ROOT, "build", "mappings", version + ".txt")
    classes = {}
    if os.path.isfile(path):
        cur = None
        with open(path, encoding="utf-8", errors="replace") as f:
            for line in f:
                if line.startswith("#"): continue
                if not line.startswith(" "):
                    m = re.match(r"(\S+) -> (\S+):", line)
                    if m: cur = m.group(2); classes[cur] = (m.group(1), {})
                elif cur and "(" in line:
                    m = re.match(r"\s+(?:\d+:\d+:)?\S+ (\S+)\(.*\)(?::\d+(?::\d+)?)? -> (\S+)", line)
                    if m:
                        name = m.group(1).split(".")[-1]
                        classes[cur][1].setdefault(m.group(2), name)
    _maps[version] = classes
    return classes


FRAME = re.compile(r"^\s*at ([\w$.]+)\.([\w$<>-]+)\(")


def frames(text, version):
    """The stack's frames, read back: [(class, method)]."""
    m = mapping(version)
    out = []
    for line in text.splitlines():
        f = FRAME.match(line)
        if not f: continue
        cls, meth = f.group(1), f.group(2)
        if cls in m:
            orig, methods = m[cls]
            cls, meth = orig, methods.get(meth, meth)
        out.append((cls, meth))
    return out


def where(fr):
    """The problem's place: the first frame of Glassio's own code (else of a library it uses, else the system's top)."""
    for c, mth in fr:
        if c.startswith("com.glasslauncher"): return f"{c.replace('com.glasslauncher.tv.', '')}.{mth}"
    for c, mth in fr:
        if not c.startswith(SYSTEM): return f"{c}.{mth}"
    return f"system: {fr[0][0]}.{fr[0][1]}" if fr else "no stack"


def parse(text):
    """One report (an issue's body or a comment): its problems, each with its version, kind, title and stack. A day's
    report holds several, each starting "■ title (kind, ×count, …)"."""
    one = parse_one(text)
    blocks = re.split(r"(?m)^■ ", one["stack"])
    if len(blocks) <= 1: return [one]
    out = []
    for b in blocks[1:]:
        m = re.match(r"(.*) \((\w+), ×(\d+)", b)
        out.append({"version": one["version"], "kind": m.group(2) if m else one["kind"], "title": m.group(1) if m else one["title"],
                    "stack": b, "count": int(m.group(3)) if m else 1})
    return out


def parse_one(text):
    v = re.search(r"Glassio (\d+\.\d+\.\d+)", text)
    kind = re.search(r"no crash\*\* \((\w+)\)", text)
    title = re.search(r"^> (?:Found by Glassio itself: )?(.+)$", text, re.M)
    found = re.search(r"<summary>What was found</summary>\s*```text\n(.*?)```", text, re.S)
    return {"version": v.group(1) if v else "?", "kind": kind.group(1) if kind else "?", "title": title.group(1).strip() if title else "",
            "stack": found.group(1) if found else ""}


def device_of(issue_body, issue_title):
    m = re.search(r"```text\n(?:Glassio [^\n]*\n)?([^\n]*×[^\n]*)\n(Android [^\n]*)", issue_body or "")
    if m: return m.group(1).split("·")[0].strip() + " · " + m.group(2).split(" (")[0]
    return issue_title.replace("[TV auto] ", "")


def triage(days):
    since = (datetime.date.today() - datetime.timedelta(days=days)).isoformat()
    issues = gh(f"repos/{REPO}/issues?labels=auto-error&state=all&since={since}&per_page=100")
    problems = collections.OrderedDict()
    # (A test, or one closed as not a real problem, isn't counted.)
    issues = [i for i in issues if i.get("state_reason") != "not_planned" and "test" not in [l["name"] for l in i.get("labels", [])]]
    for i in issues:
        tv = device_of(i.get("body", ""), i["title"])
        texts = [(i.get("body") or "", i["created_at"])]
        if i.get("comments"):
            texts += [(c["body"], c["created_at"]) for c in gh(f"repos/{REPO}/issues/{i['number']}/comments?per_page=100")]
        for text, at in [(t, a) for t0, a in texts for t in [t0]]:
          for r in parse(text):
            if not r["stack"] and r["kind"] == "?": continue
            fr = frames(r["stack"], r["version"])
            key = f"{r['kind']} · {where(fr)}"
            p = problems.setdefault(key, {"problem": key, "kind": r["kind"], "title": r["title"][:120], "tvs": set(), "reports": 0,
                                           "versions": set(), "issues": set(), "first": at, "last": at, "mapped": bool(mapping(r["version"]))})
            p["tvs"].add(tv); p["reports"] += r.get("count", 1); p["versions"].add(r["version"]); p["issues"].add(i["number"])
            p["first"] = min(p["first"], at); p["last"] = max(p["last"], at)
    rows = sorted(problems.values(), key=lambda p: (-len(p["tvs"]), -p["reports"]))
    for p in rows:
        p["tvs"] = sorted(p["tvs"]); p["versions"] = sorted(p["versions"]); p["issues"] = sorted(p["issues"])
    os.makedirs(os.path.join(ROOT, "build", "reports"), exist_ok=True)
    data = {"made": datetime.datetime.now().isoformat(timespec="minutes"), "days": days, "issues": len(issues), "problems": rows}
    with open(os.path.join(ROOT, "build", "reports", "triage.json"), "w") as f: json.dump(data, f, ensure_ascii=False, indent=1)
    # The dashboard's rows, in plain Arabic (his ask: clear and simple, no code): what, where, how many, its status.
    known = json.load(open(os.path.join(ROOT, "tools", "reports", "known.json")))
    simple = []
    for p in rows:
        key = p["problem"] + ("" if p["mapped"] else " (no mapping)")
        place = next((ar for m, ar in known["places"] if m in key), "")
        st = next((x for x in known["status"] if x["match"] in key), None)
        word = known["statusWords"][st["status"] if st else "open"]
        if st and st["status"] == "fixed": word += " بالتحديث الجاي" if st.get("in") == "next" else " بنسخة " + st["in"]
        simple.append({"id": key, "what": known["kinds"].get(p["kind"], p["kind"]), "where": place or "—", "tvs": len(p["tvs"]),
                       "times": p["reports"], "status": word, "group": st["status"] if st else "open", "note": st["note"] if st else "",
                       "last": p["last"][:10], "devices": "; ".join(p["tvs"])})
    with open(os.path.join(ROOT, "build", "reports", "dashboard.json"), "w") as f:
        f.write("[\n" + ",\n".join(json.dumps(r, ensure_ascii=False) for r in simple) + "\n]\n")
    # Rows for the dashboard: one a problem.
    flat = [{"problem": p["problem"], "kind": p["kind"], "example": p["title"], "tvs": len(p["tvs"]), "reports": p["reports"],
             "versions": ", ".join(p["versions"]), "tv_list": "; ".join(p["tvs"]), "issues": " ".join("#%d" % n for n in p["issues"]),
             "first": p["first"][:10], "last": p["last"][:10], "decoded": "yes" if p["mapped"] else "no"} for p in rows]
    with open(os.path.join(ROOT, "build", "reports", "problems.json"), "w") as f:
        f.write("[\n" + ",\n".join(json.dumps(r, ensure_ascii=False) for r in flat) + "\n]\n")
    with open(os.path.join(ROOT, "build", "reports", "triage.md"), "w") as f:
        f.write(f"# Problems from TVs, last {days} days ({len(issues)} issues)\n\n| TVs | Reports | Problem | Versions | Issues |\n|---:|---:|---|---|---|\n")
        for p in rows:
            f.write(f"| {len(p['tvs'])} | {p['reports']} | {p['problem']}{'' if p['mapped'] else ' (no mapping)'} | {', '.join(p['versions'])} | {' '.join('#%d' % n for n in p['issues'])} |\n")
    print(open(os.path.join(ROOT, "build", "reports", "triage.md")).read())


def fixed(sig, version, note=""):
    key = next((l.split("=", 1)[1].strip() for l in open(os.path.join(ROOT, "local.properties")) if l.startswith("REPORT_ADMIN_KEY=")), "")
    url = next((l.split("=", 1)[1].strip() for l in open(os.path.join(ROOT, "local.properties")) if l.startswith("REPORT_URL=")), "")
    req = urllib.request.Request(url.rstrip("/") + "/admin/fixed", data=json.dumps({"sig": sig, "version": version, "note": note}).encode(),
                                 headers={"Authorization": "Bearer " + key, "Content-Type": "application/json", "User-Agent": "glassio-triage/1"}, method="POST")
    print(urllib.request.urlopen(req, timeout=60).read().decode())


if __name__ == "__main__":
    a = sys.argv[1:]
    if a and a[0] == "fixed": fixed(a[1], a[2], " ".join(a[3:]))
    else: triage(int(a[a.index("--days") + 1]) if "--days" in a else 30)
