#!/usr/bin/env python3
"""Puts translated strings into the app: build/i18n/<lang>.<n>.json (English -> translation) -> app/src/main/assets/i18n/<lang>.tsv
(and app/src/github/assets/i18n/<lang>.github.tsv for the words of what only the GitHub build has).

Only strings that extract.py finds on the screens are kept; a translation equal to its English is left out (it
shows the same anyway). Run from the repository's root: tools/i18n/extract.py, translate, tools/i18n/merge.py.
"""
import glob, json, os, re, sys
LANGS = ["ar", "fa", "tr", "fr", "es", "de", "ru", "pt", "it", "ja", "hi", "ms", "sv", "nl"]
# (Files are read in the order of their numbers: a later one corrects an earlier one. By name, 60 came before 7.)
rx = re.compile(r"\.(\d+)\.json$")
num = lambda f: int(rx.search(f).group(1))
keys = json.load(open("build/i18n/en.json"))
# The hand table's own words (I18n.kt) too: the table has no column for the newer languages.
if os.path.exists("build/i18n/en_table_only.json"):
    keys += [k for k in json.load(open("build/i18n/en_table_only.json")) if k not in set(keys)]
os.makedirs("app/src/main/assets/i18n", exist_ok=True)
os.makedirs("app/src/github/assets/i18n", exist_ok=True)
# What marks a text of the GitHub build's own (Gemini's helpers and Your own widget).
GITHUB_ONLY = ("Gemini", "best source", "No source that fits", "none fits your rules", "REMUX", "Source badges", "never its address", "Your add-ons are asked about", "Store icon", "A store in your dock", "The new Store icon", "OK installs or updates an app", "Badges for every title", "a pack people made for Nuvio", "adge pack", "packs people made", "pack's look", "The pack couldn't", "No badges could", "Make a pack", "Glassio's own look", "a pack's link", "that very source to Stremio", "source from outside", "one exact source", "the source it is given", "Stremio Origin plays the one", "started in Stremio or", "Link Stremio Origin", "Stremio Origin is linked", "four digits it shows", "Stremio Origin takes no code", "Stremio Origin starts a title", "F-Droid", "ift card", "aistudio", "Your own widget", "Ask Glassio", "Describe a look", "Picked for you", "Search by description", "\u2726",
               "Say what you want in your own words", "It changes settings, opens apps", "A song's lyrics translated under", "Search by a description, a row", "Widgets \u2192 \u2728")
esc = lambda s: s.replace("\r", "").replace("\n", "\\n")
bad = 0
for lang in LANGS:
    got = {}
    for f in sorted((f for f in glob.glob(f"build/i18n/{lang}.*.json") if rx.search(f)), key=num):
        got.update(json.load(open(f)))
    missing = [k for k in keys if not str(got.get(k, "")).strip()]
    rows = []
    for k in keys:
        v = str(got.get(k, "")).strip("\r\n")
        if not v.strip() or v == k or "\t" in k or "\t" in v:
            continue
        # A value's place ({n}) must come through: a translation that lost one would show without the number or name.
        if k.count("{n}") != v.count("{n}"):
            print(f"{lang}: placeholder lost, left in English: {k!r}"); continue
        # A path's arrow points the way the language is read (the keys' own ◀ ▶ stay: they are the remote's).
        if lang in ("ar", "fa"):
            v = v.replace("→", "←")
        # The spaces around the words are the code's: kept as the English has them.
        lead = k[: len(k) - len(k.lstrip(" "))]; tail = k[len(k.rstrip(" ")):]
        rows.append(esc(k) + "\t" + esc(lead + v.strip(" ") + tail))
    # Words of what only the GitHub build has (Gemini's helpers) go in that build's own file: the Play APK carries none.
    gh = lambda r: any(m in r.split("\t")[0] for m in GITHUB_ONLY)
    only = [r for r in rows if gh(r)]
    rows = [r for r in rows if not gh(r)]
    open(f"app/src/main/assets/i18n/{lang}.tsv", "w", encoding="utf-8").write("\n".join(rows) + "\n")
    open(f"app/src/github/assets/i18n/{lang}.github.tsv", "w", encoding="utf-8").write("\n".join(only) + "\n")
    print(f"{lang}: {len(rows)} + {len(only)} (GitHub build) of {len(keys)} written, {len(missing)} missing")
    bad += len(missing)
sys.exit(1 if bad else 0)
