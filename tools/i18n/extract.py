#!/usr/bin/env python3
# Collects the English strings the screens show (for translation): string literals of the UI code that read as words.
import re, glob, sys, json
root='app/src/main/java/com/glasslauncher/tv/'
files=sorted(glob.glob(root+'ui/*.kt')+glob.glob(root+'saver/*.kt'))+[root+'data/Settings.kt']
# (The GitHub build's own screens: Your own widget.)
files+=sorted(glob.glob(root.replace('/main/','/github/')+'ui/*.kt'))
# The other files show words too (toasts, the checks of Health, widgets' words, account errors): read with stricter
# rules, since most of their strings are not for the screen (log lines, addresses, shell commands).
ui_files=set(files)
files+=sorted(f for f in glob.glob(root+'data/*.kt')+glob.glob(root+'net/*.kt')+glob.glob(root+'*.kt')+glob.glob(root.replace('/main/','/github/')+'data/AiWidget.kt')
              if f not in ui_files and not f.endswith(('PhonePage.kt','PhoneServer.kt','Report.kt','I18n.kt','DevHooks.kt','ThemeCode.kt')))
noise=re.compile(r'Glog\.|Log\.[a-z]\(|throw |error\(|Exception\(|\.run\(|shell|exec\(|setRequestProperty|addHeader|\.header\(|getString\(|optString|Regex\(|TAG|SimpleDateFormat|Health\.event\(|MediaLog|\.put\(|prefs|getSharedPreferences|Intent\(|action|\.rpc\(|query|SELECT|Uri\.parse|URL\(')
TEMPL=[]
lit=re.compile(r'"((?:[^"\\\n]|\\.)*)"')
drop=re.compile(r'(Glog\.[a-z]|Log\.[a-z]|error|Regex|require|check|Bg\.io|getSharedPreferences|getStringExtra|getBooleanExtra|putExtra|optString|optJSONObject|optJSONArray|optInt|optLong|startsWith|endsWith|removePrefix|removeSuffix|substringAfter|substringBefore|contains|setPackage|parse|label =|key =|TAG =)\s*\(?\s*$')
def unesc(t):
    return t.replace('\\"','"').replace("\\'","'").replace('\\n','\n').replace('\\\\','\\')
out={}
for f in files:
    s=open(f).read()
    s=re.sub(r'(?m)^\s*//.*$','',s); s=re.sub(r'\s//\s.*$','',s,flags=re.M)
    s=re.sub(r'"""[\s\S]*?"""','""',s)
    # A text written over several lines ("…" +\n "…") is one text on screen: joined, so its key is the whole of it.
    for _ in range(12):
        s2=re.sub(r'"((?:[^"\\\n]|\\.)*)"\s*\+\s*\n\s*"((?:[^"\\\n]|\\.)*)"',lambda m:'"'+m.group(1)+m.group(2)+'"',s)
        if s2==s: break
        s=s2
    strict=f not in ui_files
    for m in lit.finditer(s):
        t=m.group(1)
        if not re.search(r'[A-Za-z]{2}',t): continue
        before=s[max(0,m.start()-40):m.start()]
        if drop.search(before): continue
        if strict:
            ls=s.rfind('\n',0,m.start())+1; le=s.find('\n',m.end()); line=s[ls:le if le>=0 else len(s)]
            if noise.search(line): continue
            if not re.search(r'[A-Z]',t[:1]) or len(t)<4: continue
            if re.search(r'[=_|]|://|^[A-Z][A-Za-z_]+/[A-Z]',t) or ('$' in t and 'oast' not in line): continue
        if '$' in t:
            # A sentence with a value inside ("$n videos", "Sign out of $name?"): its key has {n} where the value stands,
            # and I18n finds the value again on screen. Only simple values (no quotes or braces inside the braces).
            if '"' in t or '\\$' in t: continue
            k=re.sub(r'\$\{[^{}]*\}|\$[A-Za-z_][A-Za-z0-9_]*(?:\.[a-z][A-Za-z0-9_]*)*','{n}',t)
            if '$' in k or '{n}{n}' in k: continue
            if re.search(r'://|[|=&_]|\.format\(|^[a-z.]|settings put|\bpm \b',k.replace('{n}','')): continue
            k=unesc(k).strip(); k=re.sub(r'^·\s*','',k); k=re.sub(r'^→\s*','',k)
            for part in k.split(' · '):
                part=part.strip()
                if re.search(r'[}<\t#]|/t/p|/com\.|DESC|HTTP|S\{n\}E|^[a-z]|slow before|States made',part.replace('{n}','').strip() or 'x') and '{n}' in part: continue
                if '{n}' in part and len(re.findall(r'[A-Za-z]',part.replace('{n}','')))>=1 and part.count('{n}')<=3: TEMPL.append((part,f.split('/')[-1]))
                elif '{n}' not in part and ' ' in part and part[:1].isupper(): out.setdefault(part,f.split('/')[-1])
            continue
        t=unesc(t)
        k=t.strip()
        k=re.sub(r'^·\s*','',k); k=re.sub(r'^→\s*','',k)
        if len(k)<2: continue
        if re.fullmatch(r'[a-z0-9_.:/,\-+#@%=&?]+',k): continue          # keys, ids, formats
        if ' ' not in k and not k[0].isupper(): continue
        if re.match(r'(https?:|content:|file:|glass[_:]|com\.|android\.|androidx\.)',k): continue
        if re.fullmatch(r'[A-Z0-9_]{3,}',k) and k not in ('OK','HDR','CAM','TV'): continue
        if re.fullmatch(r'#?[0-9A-Fa-f]{6,8}',k): continue
        out.setdefault(k,f.split('/')[-1])
for k,f in TEMPL: out.setdefault(k,f)
# The phone page (net/PhonePage.kt): only its t("…") texts, the words it shows; the rest of that file is its code.
for m in re.finditer(r't\("((?:[^"\\\n]|\\.)*)"\)',open(root+'net/PhonePage.kt').read()+open(root.replace('/main/','/github/')+'net/AiPhone.kt').read()):
    k=m.group(1).replace('\\"','"').replace('\\\\','\\')
    if k.strip(): out.setdefault(k,'PhonePage.kt')
# The phone page's settings rows (net/PhoneServer.kt, the Pref table): their titles, descriptions and choices, which the
# server sends through I18n.tr; the first two strings of a row are its key and section, not words.
_ps=open(root+'net/PhoneServer.kt').read()
for m in list(re.finditer(r'Pref\(((?:[^()]|\([^()]*\))*)\)',_ps))+list(re.finditer(r'Pref\((.*)',_ps)):
    lits=[x for x in re.findall(r'"((?:[^"\\\n]|\\.)*)"',m.group(1))][2:]
    for t in lits:
        t=unesc(t).strip()
        if len(t)>1 and re.search(r'[A-Za-z]{2}',t) and (' ' in t or t[0].isupper()) and not re.fullmatch(r'[a-z0-9_]+',t): out.setdefault(t,'PhoneServer.kt')
# Sentences shown through I18n.tr from places this script doesn't read as screens (the Gemini helpers' data code), and
# words it takes for texts that aren't: named here by hand.
for k in ("Gemini is busy: try again in a moment", "Glassio couldn't do that", "Done in part:", "The board is full: take a widget off first", "Google Play Protect blocked it"):
    out.setdefault(k,'AiMore.kt')
for k in ("EEE d MMM, HH:mm", "[the person then undid this]"): out.pop(k,None)
# The subjects of photos and videos: lists of plain words, shown with a capital.
for f,name in (('data/Photos.kt','TOPICS'),('saver/AerialSource.kt','WORDS')):
    for w in re.findall(r'"([^"]+)"',re.search(r'val '+name+r' = listOf\(([^)]*)\)',open(root+f).read()).group(1)): out.setdefault(w[0].upper()+w[1:],f.split('/')[-1])
# Sentences the data and network code puts together ("$n titles"): {n} where the value stands, as I18n finds them on screen.
for k in ("Loading {n}/{n} catalogs…", "{n} titles from {n} catalogs", "Imported {n} add-ons, {n} catalogs.", "{n} account add-ons off",
          "Couldn't read add-ons from your {n} account. Connect it first (Accounts & profiles).", "{n} titles", "{n} sources", "{n} locked", "{n} pictures", "{n} photos", "{n} lights", "{n} light", "{n} cores", "{n} km/h",
          "Trakt: {n}. Try again", "Nuvio: {n}. Try again", "{n} paused on Trakt", "Sync failed: {n}", "Failed: {n}", "Downloading {n}%", "{n} answered HTTP {n}", "Home Assistant answered HTTP {n}",
          "Synced with: {n}", "{n} added", "{n} removed", "{n} likes sent", "{n} in progress sent", "{n} couldn't be sent (tried again next time)", "already the same everywhere", "No account could be synced",
          "{n}: couldn't read ({n})", "{n}: most of its titles were missing, nothing was removed from the others", "Trakt: your watchlist is full", "Trakt: your list of favorites is full", "Trakt asked to wait", "Trakt isn't signed in",
          "Simkl's requests for today are used up: tried again tomorrow", "Glassio is up to date ({n})", "Could not check: {n}", "Update failed: {n}", "Closed {n}", "Couldn't close {n}", "{n} lights off", "{n} lights on", "{n} gives videos, not pictures: turn it on under Videos → Collections",
          "{n} is available", "Scan the TV's code again", "No Jellyfin server there", "Camera",
          "The folder can't be reached ({n})", "{n} already here (not added twice)", "Pick their catalogs below", "It is the background now", "The code was cancelled", "Pixabay didn't answer",
          "This TV has {n} of memory", "Performance is on {n}", "The videos are 4K", "{n} GB free", "Memory is low",
          "Red card", "Goal! {n}", "Nuvio connected as {n}", "Trakt connected as {n}",
          # The cameras page (MultiCamOverlay.kt, Ptz.kt).
          "🔊 Sound on · OK", "🔇 OK: sound · hold OK: move it", "◀ ▶ ▲ ▼  move", "OK: zoom", "Back: done", "▲ zoom in  ▼ out", "◀ ▶ preset", "OK: move", "Checking the camera's controls…", "Can't reach this camera's controls (ONVIF)",
          "This camera can't move", "Not a camera link with an address", "No Reolink PTZ buttons on this camera and no ONVIF cameras in Home Assistant",
          # Numbers in a row's value (the rule above leaves out what starts with a value and a small letter).
          "{n} s", "{n} rows", "{n} right", "{n} left", "{n} music files", "{n} found", "{n} sensors", "{n} set by you", "{n} h ago", "{n} days ago", "never",
          "{n} to look at. OK on a row fixes it where it can.", "{n} on now", "{n} off by Glassio", "{n} settings differ from how Glassio comes. OK on one: back to its default, or go to it", "{n} lines",
          "{n} is not installed or can't open this title", "{n} can't be opened: it has no IMDb number", "In Home Assistant as {n}", "Home Assistant refused: {n}", "Home Assistant refused the registration (HTTP {n})",
          "Home Assistant's Mobile App integration is off", "Home Assistant refused to make a token", "Home Assistant said: {n}", "Added {n} ({n} catalogs)", "{n} add-ons from your accounts: {n} new",
          "{n} no longer knows this TV: follow it again", "{n} has not opened this profile yet", "Not paired with this TV", "Pairing failed", "{n} can't open this title", "{n} gave no pictures",
          "Nothing on this TV opens that", "The plugin failed: {n}", "Couldn't get the photos", "Photo: {n}", "An-Nawawi's Forty", "Forty Hadith Qudsi",
          "Wrong email or password", "Stremio refused the code", "Nuvio refused the sign-in (HTTP {n})", "Trakt refused this account (HTTP {n})",
          "The sleep timer needs the Home button service or TV access: Glassio settings → System",
          # What a remote's button does (data/RemoteMap.kt).
          "Opens {n}", "Opens Glassio", "Turns the {n} lights off and on", "Opens the Apps folder", "Opens the recent apps", "Opens the search", "Opens the widgets", "Turns Widget home on and off",
          "Closes the app in front", "Sleep timer: each press the next time, then off", "Shows the cameras on the whole screen", "Shows multi-view", "Shows the corner camera", "Shuffles the carousel",
          "Shows the TV inputs", "Switches to {n}", "the input",
          # Health's checks.
          "Not allowed on the TV (Cancel was pressed)", "Works (it is only used when needed)", "The TV didn't answer: tried again later by itself", "Only {n} MB free on the TV", "the TV has {n} MB free",
          "{n} jobs stopped with an error since Glassio started (in the log)", "Stopped answering for 5 s or more {n} times since Glassio started", "{n} min ago"):
    out.setdefault(k,'data')
out.setdefault("Ask Glassio: a few words, Gemini does them",'AiMore.kt')
for k in ("{n} (wallpaper plugin)", "Nuvio couldn't be reached", "No answer. Try again"): out.setdefault(k,'data')
# The phone page's answers (net/PhoneServer.kt, from the uploads to post()), sent through I18n.tr.
_a=re.sub(r'\s//\s.*$','',_ps[_ps.index('private fun icon('):_ps.index('private fun manifest(')],flags=re.M)
for m in lit.finditer(_a):
    k=unesc(re.sub(r'\$\{[^{}]*\}|\$[A-Za-z_]\w*','{n}',m.group(1))).strip()
    if k.endswith(':'): k+=' {n}'
    if ' ' in k and re.match(r'[A-Z]',k) and '$' not in k and not re.search(r'Glog\.\w\($',_a[:m.start()]): out.setdefault(k,'PhoneServer.kt')
out.pop("HTTP {n}",None)
keys=sorted(out, key=lambda k:(out[k],k.lower()))
open('build/i18n/en.json','w').write(json.dumps(keys,ensure_ascii=False,indent=0))
print(len(keys),'strings',sum(len(k.split()) for k in keys),'words')
import collections
print(collections.Counter(out.values()).most_common(8))
