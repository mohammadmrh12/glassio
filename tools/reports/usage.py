#!/usr/bin/env python3
"""
How many TVs use Glassio (the GitHub build counts itself once a day): reads the relay's counts with the admin key and
writes them for the dashboard, one file a table, in build/reports/usage-*.json. Mine to run before refreshing the page.

    tools/reports/usage.py
"""
import json, os, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
props = dict(l.strip().split("=", 1) for l in open(os.path.join(ROOT, "local.properties")) if "=" in l and not l.startswith("#"))
req = urllib.request.Request(props["REPORT_URL"].rstrip("/") + "/admin/stats",
                             headers={"Authorization": "Bearer " + props["REPORT_ADMIN_KEY"], "User-Agent": "glassio-triage/1"})
s = json.loads(urllib.request.urlopen(req, timeout=60).read().decode())
out = os.path.join(ROOT, "build", "reports"); os.makedirs(out, exist_ok=True)
def write(name, rows):
    with open(os.path.join(out, f"usage-{name}.json"), "w") as f:
        f.write("[\n" + ",\n".join(json.dumps(r, ensure_ascii=False) for r in rows) + "\n]\n")
write("summary", [{"today": s["today"], "week": s["week"], "month": s["month"]}])
write("days", s["days"]); write("versions", s["versions"]); write("models", s["models"]); write("countries", s["countries"])
print(json.dumps({k: s[k] for k in ("today", "week", "month")}), len(s["days"]), "days")
