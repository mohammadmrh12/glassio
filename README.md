<img src="docs/brand/readme_banner.png" width="100%" alt="Glassio">

<p align="center">
<a href="https://github.com/mohammadmrh12/glassio/discussions"><img height="24" src="https://img.shields.io/badge/Discussions-GitHub-2EA2C4?style=for-the-badge&logo=github&logoColor=white" alt="Discussions"></a><br>
<a href="#install"><img height="24" src="https://img.shields.io/badge/Downloader-8383651-F37A22?style=for-the-badge&logo=data:image/svg%2bxml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCAyNCAyNCI+PHBhdGggZmlsbD0id2hpdGUiIGQ9Ik0xMSAzaDJ2MTBsMy41LTMuNSAxLjQgMS40TDEyIDE2LjggNi4xIDEwLjlsMS40LTEuNEwxMSAxM3pNNSAxOWgxNHYySDV6Ii8+PC9zdmc+" alt="Downloader code 8383651"></a>&nbsp;<a href="https://github.com/mohammadmrh12/glassio/releases/latest"><img height="24" src="https://img.shields.io/github/v/release/mohammadmrh12/glassio?style=for-the-badge&label=Download&color=6E5BFF" alt="Download the latest release"></a><br>
<a href="https://play.google.com/store/apps/details?id=com.glasslauncher.tv.play"><img height="24" src="https://img.shields.io/badge/Get_it_on-Google_Play-34A853?style=for-the-badge&logo=googleplay&logoColor=white" alt="Get it on Google Play"></a>
<a href="https://docs.google.com/forms/d/e/1FAIpQLSfkYGUIjlmiILScad6Vj4ci7Ix2RatqrXdyCWbM-sSh04rAzg/viewform"><img height="24" src="https://img.shields.io/badge/Support-Glassio-DB2777?style=for-the-badge&logo=githubsponsors&logoColor=white" alt="Support Glassio"></a>
<a href="https://github.com/mohammadmrh12/glassio/releases"><img height="24" src="https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fmohammadmrh12%2Fglassio%2Fbadges%2Fdownloads.json&style=for-the-badge&cacheSeconds=1800" alt="Total downloads across all releases"></a>
</p>

**An Apple TV–style home screen for Google TV / Android TV.** Real liquid glass, your Nuvio, Stremio and Jellyfin
catalogs with trailers, widgets everywhere, Home Assistant, music with lyrics, a 4K / HDR screensaver and much more.
Free and open source, built with Kotlin and Jetpack Compose. Tested on the Google TV Streamer (4K) and a 2 GB TCL;
also [on Google Play](https://play.google.com/store/apps/details?id=com.glasslauncher.tv.play).

[العربية — دليل الاستخدام](docs/README.ar.md) · [Install](#install) · [Changelog](CHANGELOG.md) · [Discussions](https://github.com/mohammadmrh12/glassio/discussions) · [Report a bug](https://github.com/mohammadmrh12/glassio/issues/new/choose) · [Contributing](CONTRIBUTING.md)

![Home](docs/screenshots/50-home.jpg)

<details>
<summary><b>More screenshots</b></summary>

| | |
|---|---|
| ![Carousel](docs/screenshots/81-carousel.jpg) | ![Library](docs/screenshots/52-library-continue-watching.jpg) |
| ![Dock with glow](docs/screenshots/51-dock-glow.jpg) | ![Petrol glass](docs/screenshots/70-home-petrol-glass.jpg) |
| ![Menu with TV info](docs/screenshots/53-menu-tv-info.jpg) | ![Themes](docs/screenshots/41-menu-themes.jpg) |
| ![Screensaver, Netflix style](docs/screenshots/54-screensaver-netflix.jpg) | ![Trailers screensaver](docs/screenshots/72-screensaver-trailers.jpg) |
| ![Apps folder](docs/screenshots/05-apps-folder.jpg) | ![Black on white](docs/screenshots/45-theme-black-on-white.jpg) |
| ![Setup: Hello](docs/screenshots/55-setup-hello.jpg) | ![Setup: Connect](docs/screenshots/57-setup-connect.jpg) |

</details>

---

## What's new in 6.3

- **A new start** — a new install opens with the maker's own setup: the Comfortable carousel with badges, Play starting the
  best source, the widgets' row and a calmer dock. A TV that has Glassio already stays as it is (for this look there, the
  theme code is `GL3-HM15R`).
- **Photos on the screensaver** — your own, sent many at a time from your phone, a network folder, or any photo source.
- **Badges for every title** — 4K, Dolby Vision, REMUX, the size and the add-on under each title, found by themselves, in
  Glassio's looks or any badge pack made for Nuvio; on the Library's posters too, with the critics' scores.
- **Set up with your phone** — one scan, and every step gets its tick by itself.
- **The right source for your TV** — Play opens the page, starts the best source at once, leaves the pick to the app, or lets
  you choose from all of them; your screen and your internet's speed decide which is best (Stremio and Stremio Origin; a
  Nuvio app makes its own pick).
- **Continue Watching from your apps** — Stremio Origin, Netflix and others that keep such a list, in the Library's row.
- **Copy add-ons** — between Nuvio and Stremio, or from one profile to another.
- **An account for each person** — every profile signs in to its own Trakt, Simkl and Stremio.
- **Safer accounts** — Glassio never wipes a watched record on Simkl, and the sync only removes what you took out
  yourself. Please update if you use either.
- **Arabic and Persian** sentences with names in Latin letters read in their right order.

Before: **6.2** — Home Assistant cards and smarter alerts, fonts, Get apps · **6.1** — network folders (a NAS, Home Assistant's media), buttons over your background · **6.0** — Home
Assistant linked by a code, a remote on your phone, the Comfortable carousel, wallpaper plugins. Every version is in the
[CHANGELOG](CHANGELOG.md).

## Features

**Watch**
- **Home screen** — an endless carousel from your Nuvio / Stremio / Jellyfin catalogs with trailers (subtitles in your
  language), logos, ratings, the cast and where to watch; titles open in Nuvio (or any fork), Stremio, Stremio Origin,
  Jellyfin or the streaming app itself (Netflix, Apple TV, Prime Video, Disney+).
- **Continue Watching & Library** — from Nuvio (one Glassio per profile, with its PIN), Stremio, Trakt, Simkl and
  Jellyfin, kept in step.
- **Search** — films, series, YouTube videos and songs, opened where you can watch them, with the selected title's scores
  and its best source.
- **Channels** — select YouTube, Shahid, Netflix… in the dock and its rows take the carousel's place.

**Make it yours**
- **Liquid glass & your look** — real refraction, six themes, one colour for the whole look, floating icons, seven fonts or
  your own with its size, app-opening animations, and short theme codes to share a look.
- **Dock & icons** — tvOS-style focus, glow and bounce, icon packs and the Apple TV icon library, an Apps folder, app lock.
- **Widgets** — a board over the home screen (or as the home screen), a row above the dock, pinned on the home screen,
  over any app and on the screensaver: clock, weather, calendar, now playing, cameras, Hue and Home Assistant, TV info,
  prayer times, live matches, stocks, news, a photo frame, notes, shortcuts and games.
- **Backgrounds** — 4K photos (Bing, Windows Spotlight, paintings, Unsplash, Pexels, Pixabay, your own, favourites),
  a folder on your NAS or Home Assistant's media, Projectivy wallpaper plugins, your own picture or video, and a large
  glass clock with a depth effect.
- **Screensaver** — 4K / HDR / Dolby Vision aerials, your videos, YouTube playlists, Pexels and Pixabay, trailers or
  posters, with sound or your music; Apple, Netflix, large glass or analog clock; on the home screen itself (One player),
  with your widgets and cameras one press away.
- **Menu** — a Control Center at the settings button: weather, TV info, a camera, widgets, inputs, themes, music, and
  every look and screensaver choice.

**Your home**
- **Home Assistant** — linked by a QR code: your devices, rooms and scenes as widgets, buttons and a menu page, alerts
  with sounds, the TV as a device in Home Assistant, what plays on your phone's lock screen, and a remote on your phone.
  [More below](#home-assistant).
- **Hue lights** that follow the screen, **cameras** with multi-view and PTZ, a **doorbell** pop-up over any app.
- **Music** — Now Playing from any music app: a full-screen player, a dynamic island (also on the screensaver), lyrics in
  time with the song (GitHub version), shuffle and the same song again.

**Your TV**
- **TV & remote** — HDMI inputs, any remote button (press, double press and hold, even buttons the TV keeps for itself),
  the Hold Home app switcher, recent apps, a sleep timer, clean and speed up, the VPN on and off, tidying away the TV's
  unneeded apps, a mouse or air mouse with Glassio's own keyboard.
- **Get apps** (GitHub version) — Nuvio and its forks, Stremio, SmartTube and others from their makers' pages, signed in
  with your account.
- **Ask Glassio** (GitHub version, your own free Gemini key) — say what you want in your own words: it changes settings,
  opens apps, dims the lights and finds a film from a description, with Undo.
- **Easy to live with** — first-run setup with QR sign-ins, backup and restore, sync between your TVs, managing from your
  phone, 14 languages (the TV's own by default), updates from GitHub, *Recommended for this TV* and Lite for weaker TVs,
  Glassio checking itself and fixing what it can (Health), touch on tablets.

---

## Get started

<a href="https://aftv.news/8383651"><img src="docs/brand/downloader_code.png" width="100%" alt="Downloader code 8383651: open Downloader, type 8383651, press Go"></a>

<a id="install"></a>

<p align="center"><a href="https://play.google.com/store/apps/details?id=com.glasslauncher.tv.play"><img height="84" src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play"></a></p>

### <img src="docs/icons/download.svg" width="22" alt=""> Install with Downloader

| Step | On the TV |
|:--:|---|
| **1** | Install **Downloader** from Google Play or the Amazon Appstore |
| **2** | Open it, type **`8383651`** and press **Go** |
| **3** | When the TV asks, let Downloader install apps (**Allow from this source**) |
| **4** | Press **Install**, then **Open** — the setup walks you through accounts, catalogs and the look |

> [!NOTE]
> **Fire TV:** Settings → My Fire TV → Developer options → **Install unknown apps** → Downloader → On.
> You need Downloader only once: updates come inside Glassio.

<details>
<summary><img src="docs/icons/download.svg" width="18" alt=""> <b>Other ways to install</b> — release page, computer or USB stick</summary>

- **Google Play**: [Glassio: TV Home Screen](https://play.google.com/store/apps/details?id=com.glasslauncher.tv.play), updated by the store. It is a separate app with Play's rules: no trailers, lyrics, Gemini helpers,
  *Get apps* or icon pack installs, and its permissions are given by hand. The GitHub version above has everything; the two can share a backup.
- **Release page**: download `Glassio-x.y.z.apk` from [the latest release](https://github.com/mohammadmrh12/glassio/releases/latest).
- **From a computer** (TV access on, same network):
  ```sh
  adb connect <tv-ip>:5555
  adb install -r Glassio-x.y.z.apk
  ```
- **USB stick**: copy the APK on it and open it with a file manager on the TV.
</details>

### <img src="docs/icons/home.svg" width="22" alt=""> Make Glassio your Home button

Google TV always sends Home to its own launcher; Glassio catches it with an accessibility service.

| Step | On the TV |
|:--:|---|
| **1** | Settings → **System** → *Turn on the accessibility service* → **Glassio** → On |
| **2** | When the TV asks **Allow USB debugging?** tick **Always allow**, then **Allow** |

> [!TIP]
> **Recommended, once from a computer** — keeps the service on after updates and lets Glassio run the TV screensaver:
> ```sh
> adb shell pm grant com.glasslauncher.tv \
>   android.permission.WRITE_SECURE_SETTINGS
> ```

> [!TIP]
> **Moving from another TV?** Settings → System → **Back up now** there, then *Restore backup* in the setup here —
> or keep both TVs the same with **Settings → System → Sync between TVs**.

---

## Setup guides

Open a guide to read it. Every path starts in Glassio's **Settings** (the button at the top of the home screen).

<details>
<summary><b><img src="docs/icons/stack.svg" width="18" alt=""> Catalogs</b> — fill the carousel from your Nuvio / Stremio add-ons</summary>

- **Catalogs & add-ons → Add from my phone (QR)**: scan the code (same Wi-Fi) and paste manifest links
  (`https://…/manifest.json`) and, if you like, your TMDB token.
- Or **Accounts & profiles → Nuvio / Stremio**: sign in and the account's add-ons come with it.
- Pick the catalogs you want; *Refresh catalogs* reloads them.
- Titles open in **Accounts & profiles → Open titles in**: Nuvio Legacy, the official Nuvio app, Nuvio Arc, Re-Shaped,
  Nuvio One, any other Nuvio fork, Stremio or Stremio Origin. **Auto** picks the first one installed.
</details>

<details>
<summary><b><img src="docs/icons/key.svg" width="18" alt=""> TMDB token</b> — logos, full-size pictures, ratings and the synopsis in your language</summary>

1. Make a free account at [themoviedb.org](https://www.themoviedb.org/) → Settings → API → copy the **API Read Access Token**
   (the long one starting `eyJ…`).
2. Paste it in **Accounts & profiles → TMDB token** (easier from *Manage from phone*; the key window shows a QR to TMDB's page).
3. **Carousel → Synopsis language**: 24 languages; English when a title has none in yours.
</details>

<details>
<summary><b><img src="docs/icons/play.svg" width="18" alt=""> Continue Watching</b> — from Nuvio, Stremio, Trakt, Simkl and Jellyfin</summary>

- **Accounts & profiles**: sign in to Nuvio, Stremio, Trakt, Simkl or Jellyfin with a code or QR on your phone — no
  password on the TV. Each Nuvio profile gets its own Glassio (with its PIN, if it has one) and its own Trakt, Simkl and
  Stremio sign-ins.
- **Nuvio Legacy** without an account: Glassio reads what it plays from the TV itself (needs *TV access*, below).
- **Continue Watching & Library**: where it shows in the carousel, how many slides lead, Next Up, progress, clearing the list.
- **Continue Watching & Library → Sources → Apps on this TV**: an app that gives the TV its own list (Stremio Origin, Netflix…)
  joins the Library's row, by its own switch; OK goes on in that app.
- A title leaves the list when you finish it or remove it — removing it here removes it where it came from.
</details>

<details>
<summary><b><img src="docs/icons/unlock.svg" width="18" alt=""> TV access (ADB)</b> — one time, for the TV screensaver, Nuvio Legacy, Get apps and silent updates</summary>

**System** walks you through it; each row shows what's already done:
1. **Open About** → press OK on *Android TV OS build* **7 times** (you're now a developer).
2. **Open Developer options** → turn on **USB debugging** (some TVs: *Network debugging*).
3. **Allow Glassio** → tick **Always allow from this computer** → OK. Asked only once.

Glassio talks to the TV's adb on the TV itself; nothing leaves your home.
</details>

<details>
<summary><b><img src="docs/icons/download.svg" width="18" alt=""> Get apps</b> — Nuvio, Stremio, SmartTube and more, signed in with your account (GitHub version)</summary>

- **System → Get apps** (also under **Accounts & profiles → Open titles in**): Nuvio, Nuvio Legacy, Nuvio Arc, Nuvio One,
  Nuvio + IPTV, Stremio, Stremio Origin, SmartTube, Electric Eel and TizenTube, each from its maker's own page, the right
  file for your TV. Each row says if it's up to date; OK installs or updates it (silently with TV access).
- Choose an app under *Open titles in* that isn't on the TV, and OK installs it.
- **Signed in with your account**: a Nuvio or Stremio app installed from here is signed in with the account Glassio
  has. For one already on the TV: *Accounts & profiles → Nuvio → Sign a Nuvio app in* (or *Stremio → Sign a Stremio app
  in*), then open the app's sign-in page: Glassio reads its QR code and approves it. A Stremio app gets a session of its
  own, so signing out there leaves Glassio signed in.
</details>

<details>
<summary><b><img src="docs/icons/key.svg" width="18" alt=""> Gemini key and Ask Glassio</b> — say what you want; your own widgets (GitHub version)</summary>

1. Sign in at [aistudio.google.com](https://aistudio.google.com/) with a Google account → **Get API key** → copy it. It is free.
2. Paste it in **Look, menu & widgets → Gemini key** (easier from *Manage from phone*; the window shows a QR to that page,
   and the first-run setup has a page for every key).
3. **Ask Glassio** (a row for the menu: *Add more*; or a remote button): type or speak what you want — "a smaller dock in red", "open
   Netflix", "living room lights at 30 %", "sleep in 45 minutes", "where are the screensaver's videos?". It says what it
   did, with **Undo**, and you can go on in the same window.
4. **Your own widget**: ✨ in the widgets board's head, then a few words ("the dollar in dinars", "films in cinemas").
5. With the key you also get the lyrics translated (*Music & app rows → Lyrics*), search by a description, *Picked for
   you* in the Library, *Previously on* and a line at the end of a match. Each has its own switch.

What goes to Google, and when, is in the [privacy policy](docs/PRIVACY.md). Without a key nothing is sent.
</details>

<details>
<summary><b><img src="docs/icons/apps.svg" width="18" alt=""> Icons and fonts</b> — icon packs, the Apple TV library, one app at a time; your font</summary>

- **One app**: on the home screen hold **OK** on it → **Change icon**: suggested, Apple TV icons, any icon pack (with
  search), a photo on the TV, a link, your phone, or the original. *Install an icon pack* is there too.
- **Every app at once**: install a Projectivy / ADW / Nova / Blueprint pack, then **Dock & icons → Icon pack**.
- **Many from files**: put `<package>.png` files (e.g. `com.netflix.ninja.png`) in the icon folder shown in
  **Dock & icons**, then *Import icons from the icon folder*.
- **Fonts**: **Look, menu & widgets → Font** (Inter, Comfortaa, Manrope, DM Sans, Outfit, Figtree, Readex Pro), *Your font* for a
  .ttf / .otf from the TV's storage or sent from the phone page, and *Text size*.
</details>

<details>
<summary><b><img src="docs/icons/image.svg" width="18" alt=""> Backgrounds and the screensaver</b> — photos, your NAS, wallpaper plugins, 4K / HDR videos</summary>

- **Background & screensaver → Background**: title backdrops, your picture, photos (pick the source) or videos.
- **Network folders**: a folder on your NAS, PC or home server over WebDAV (with its name and password), or Home
  Assistant's media library; nothing is copied to the TV.
- **Wallpaper plugins**: Projectivy wallpaper plugins you install show up by themselves, with their pictures or videos.
- **Screensaver → Type**: videos, posters with logos, photos, trailers, or the TV's own screensaver app. *One player* plays it on
  the home screen itself. **Videos** → *Collections* (Apple tvOS, Amazon Fire TV, Jetson Creative, Robin Fourcade, Pexels
  and Pixabay with your own key) and/or **My videos**, and the *Quality* (1080p up to Dolby Vision).
- **Glassio is the TV screensaver (ADB)** starts it in every app when the TV is idle.
- While it plays: **◀ ▶** change the video, **OK** shows or hides the info, hold **OK** for its menu (keep, loop or hide
  a video, sound), **▲** opens the music island, **▼** brings up the cameras or your widgets.
</details>

<details>
<summary><b><img src="docs/icons/sync.svg" width="18" alt=""> Sync between your TVs</b> — one main TV, the others follow it</summary>

1. On the main TV: **System → Sync between TVs → This TV → Main TV**, then **Add a TV** shows a 4-digit code.
2. On the other TV: **System → Sync between TVs → This TV → Follows another TV**, pick the main TV and type the code.
3. Choose what it takes (look, dock, home screen, channels, screensaver, add-ons, library) and **Automatic** or **Manual**.

Keys, Hue, cameras, remote buttons and the app lock move only if you turn them on. Sign-ins never move — sign in on each TV.
</details>

<details>
<summary><b><img src="docs/icons/light-bulb.svg" width="18" alt=""> Hue lights</b> — your lights in the colours of the screen</summary>

**Smart home → Hue lights**: find the bridge and press its button, then give each light a part of the screen (or use a Hue
entertainment area). *Blink it* shows which light is which. Choose what they follow — the picture, trailers, the
screensaver, music — and what happens when you open an app or the TV turns off.
</details>

<details>
<summary><b><img src="docs/icons/sun.svg" width="18" alt=""> Weather, artwork and performance</b></summary>

- **Weather**: Look, menu & widgets → *Weather* and *Weather city* (empty: from the TV's time zone), Fahrenheit. Free, no key.
- **Artwork**: Carousel → *Artwork* (main, second picture, highest resolution, the add-on's). Hold OK on the carousel
  to switch one title's picture; Glassio remembers it.
- **System → Performance → Mode**: **Auto** picks for the TV (a 2 GB TCL gets *Performance*, a Google TV Streamer
  *Balanced*), *Lite* keeps the look and uses less memory, *Recommended for this TV* puts everything back; any option
  you change yourself is kept.
</details>

---

## Home Assistant

**Link it:** Settings → **Smart home → Link Home Assistant** shows a QR code. Scan it with your phone and sign in on Home
Assistant's own page: that's all. Glassio finds Home Assistant on your network by itself (the setup's keys page has it too).

| | What you get |
|---|---|
| <img src="docs/icons/light-bulb.svg" width="18" alt=""> **Your devices** | Lights, switches, thermostats, blinds, locks, sensors, scenes and scripts as widgets (Widget store → **Home Assistant**), on remote buttons and on the menu's **Home** page. Cards for a whole room, a media player with its artwork, low batteries, and your scenes in a row. |
| <img src="docs/icons/bell.svg" width="18" alt=""> **Alerts** | A card over any app when a door opens, motion is seen, a number goes above or below a limit, or a door stays open, with a sound for each kind, quiet hours and the alert read aloud. Smart home → *Alerts and cards*. |
| <img src="docs/icons/home.svg" width="18" alt=""> **The TV in Home Assistant** | The TV becomes a device (Mobile App integration): what's on screen, the app in front, what plays. `notify.mobile_app_<your_tv>` shows a card on the TV; with *Home Assistant runs Glassio* on, it can also play, pause, open an app, start the screensaver or turn the TV off. |
| <img src="docs/icons/device-mobile.svg" width="18" alt=""> **What plays, on your phone** | A live notification on your phones (a Live Activity on iPhone) with the title, Play / Pause, Next and TV off; a tap opens a remote for the TV. |
| <img src="docs/icons/play.svg" width="18" alt=""> **A remote on your phone** | A dashboard named after the TV in Home Assistant: a touch pad, the buttons, and typing into the TV's text fields. |
| <img src="docs/icons/device-camera-video.svg" width="18" alt=""> **Cameras & doorbell** | Any camera Home Assistant shows, in the menu, the corner or multi-view; the doorbell's camera pops up over any app. |

<details>
<summary><img src="docs/icons/bell.svg" width="18" alt=""> <b>A card on the TV from an automation</b></summary>

```yaml
action: notify.mobile_app_<your_tv>
data:
  title: Front door
  message: Someone is at the door
  data:
    image: /api/image_proxy/image.front_door   # optional: a picture on the card (a path of Home Assistant's, or a full address)
    seconds: 20
    # camera: Front door   # or, instead of a picture: that camera pops up live
```

`message: command_screensaver` (or `command_tv_off`, `command_launch_app` with `package_name`) runs a command instead,
when *Home Assistant runs Glassio* is on. `message: clear_notification` closes the card.
</details>

<a id="doorbell-pop-up"></a>
<details>
<summary><img src="docs/icons/bell.svg" width="18" alt=""> <b>Doorbell pop-up</b></summary>

Settings → **Smart home → Doorbell pop-up**. **Try it** shows it straight away.

**Easiest, no automation**: with Home Assistant linked (or its link and a long-lived access token added under *Straight
from Home Assistant*), pick the **doorbell sensor**; Glassio watches it itself.

**Or from an automation** — the same request PiPup takes:

```yaml
# configuration.yaml
rest_command:
  glassio_doorbell:
    url: "http://<tv-ip>:7979/notify"
    method: POST
    content_type: "application/json"
    payload: '{"camera": "Front door", "duration": 30, "title": "Front Door", "message": "Someone is at the door"}'
```

Call `rest_command.glassio_doorbell` when the doorbell rings. `camera` is one of your cameras in Glassio (or send
`video_url`); everything is optional. Keep port 7979 on your home network.
</details>

<details>
<summary><img src="docs/icons/webhook.svg" width="18" alt=""> <b>Webhook: when a title opens</b></summary>

Every title opened from the carousel can be posted to a webhook — to dim the lights for a film:

```json
{ "event": "launch", "title": "Severance", "type": "series", "id": "tt11280740", "app": "space.nuvio.nativelegacy" }
```

**1. The automation** (Settings → Automations → Create → Edit in YAML):

```yaml
alias: Glassio – title opened
mode: queued
triggers:
  - trigger: webhook
    webhook_id: glass_launcher_CHANGE_ME   # pick a long random id
    allowed_methods: [POST]
    local_only: true
actions:
  - event: glass_launcher          # re-fired for your other automations
    event_data:
      title: "{{ trigger.json.title }}"
      type: "{{ trigger.json.type }}"
      id: "{{ trigger.json.id }}"
  - if: "{{ trigger.json.event == 'launch' }}"
    then:
      - action: light.turn_off
        target: { area_id: living_room }
```

**2. In Glassio**: Smart home → **Home Assistant webhook** →
`http://<home-assistant-ip>:8123/api/webhook/glass_launcher_CHANGE_ME`, turn on *Tell Home Assistant when a title opens*,
then *Send a test event*. Use Home Assistant's IP address (the TV may not find `homeassistant.local`).
</details>

---

## Updates

Glassio checks for a new release when it starts and every 12 hours. An **Update** pill appears next to the clock: press
**OK** on it and it downloads and installs right there (or **About → Install update**). With TV access it's silent and
Glassio reopens by itself. Every release is signed with the same key, so it installs over the last one and keeps your settings.

**Stable or Beta** (Settings → About → Updates): Stable gets tested versions only; Beta also gets the pre-releases,
with new features first. Switch back any time.

## Something wrong?

| Problem | Fix |
|---|---|
| **Home goes to Google TV** | System → turn the accessibility service on, and run the `pm grant` line above once. |
| **No Continue Watching from Nuvio Legacy** | Finish *TV access (ADB)* in System. |
| **Catalogs stay empty** | Catalogs → *Refresh catalogs*; check each add-on link opens on your phone. |
| **Reinstalling** | System → **Back up now** first; *Restore backup* brings everything back. |
| **Something else** | Settings → About → **Report a problem**: a few words typed on the TV become an issue here, cleaned of anything private (you see all of it before it goes). |
| **Still stuck** | [Open an issue](https://github.com/mohammadmrh12/glassio/issues/new/choose) with `adb logcat -s Glassio`, or ask in [Discussions](https://github.com/mohammadmrh12/glassio/discussions). |

---

## For developers

<details>
<summary><img src="docs/icons/package.svg" width="18" alt=""> <b>Build</b></summary>

```sh
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleGithubRelease     # app/build/outputs/apk/github/release/app-github-release.apk
```
See [CONTRIBUTING.md](CONTRIBUTING.md) for testing from a computer and the settings snapshot (`--ez dump_prefs true`).
</details>

<details>
<summary><img src="docs/icons/terminal.svg" width="18" alt=""> <b>Tools and terminal helpers</b></summary>

- `tools/appletv_icons.py <out>` — builds the Apple TV icon library from Apple's public iTunes Search API (each app's tvOS
  icon, 1280×768) in default / dark / white / clear. The icons belong to their owners and aren't in this repository.
- `TV=<tv-ip>:5555 tools/push_appletv_icons.sh <out>` — copies it to the TV (`Android/data/com.glasslauncher.tv/files/appletv/`).
- `tools/framestats.py` — sums up `adb shell dumpsys gfxinfo com.glasslauncher.tv framestats` per frame stage.
- `adb shell am start -n com.glasslauncher.tv/.MainActivity` with `--ez open_folder true`, `--ei open_settings <tab>`,
  `--ez open_menu true`, `--ez open_library true`, `--ez start_saver true` or `--ez show_tour true`. Changing settings
  from a computer needs the dev key ([CONTRIBUTING.md](CONTRIBUTING.md#testing-from-a-computer)).
</details>

---

## Privacy & security

- <img src="docs/icons/shield-check.svg" width="18" alt=""> No accounts of ours, no ads, nothing counted, nothing sent by
  itself. Settings stay on the TV. Reports of a problem go only when you send them, cleaned of addresses, names and keys.
  Gemini's helpers ask Google only with your own key. [Privacy policy](docs/PRIVACY.md).
- <img src="docs/icons/device-mobile.svg" width="18" alt=""> The phone page answers only on your home network, and every
  request needs the TV's own code from its QR code (*New code* in Settings stops every page that had the old one).
- <img src="docs/icons/key.svg" width="18" alt=""> Backups hold your sign-ins — keep the file private. Sync never sends
  sign-ins, and talks only to TVs you paired. A network folder's password goes only to that folder's own address.
- <img src="docs/icons/home.svg" width="18" alt=""> The webhook, TMDB token and add-on links go only where you point them.
  The TV's adb is used on the TV itself: for the screensaver, Nuvio Legacy's playback, TV info, recent apps, remote
  buttons the TV keeps, starting with the TV, installing updates and the apps you pick in Get apps, and reading an app's
  sign-in QR code when you ask Glassio to sign it in.

## Support Glassio

Glassio is free, with no ads and nothing sold. If you'd like to help it keep going, you can send a **PlayStation gift card (PSN, USA)**
on **[the support page](https://docs.google.com/forms/d/e/1FAIpQLSfkYGUIjlmiILScad6Vj4ci7Ix2RatqrXdyCWbM-sSh04rAzg/viewform)**: type the card's code, and a note if you like. The same can be sent from inside Glassio (GitHub version):
Settings → About → *Support me*. Either way it comes straight to the developer. A star on this repository, a report of what broke, or telling a friend helps just as much.

## Supporters

Thank you to the people who keep Glassio going: **EB** ([EbM-Tech](https://github.com/EbM-Tech)), **Narmeen** and **Azad**.
They are also listed in Glassio itself, under Settings → About.

## Credits & license

Inter, Manrope, DM Sans, Outfit, Figtree, Readex Pro and Oswald typefaces (SIL Open Font License) · Icons from
[Octicons](https://primer.style/octicons) (MIT) · Weather by [Open-Meteo](https://open-meteo.com), [MET Norway](https://api.met.no) or [wttr.in](https://wttr.in) · Scores from ESPN ·
Lyrics from LRCLIB and others · Photos and videos from their makers on Pexels, Pixabay and Unsplash · Catalog data from
your add-ons · This product uses the TMDB API but is not endorsed or certified by TMDB · Where to watch: JustWatch ·
Not affiliated with Apple, Google, Nuvio or Stremio.

Copyright (C) 2026 mohammad (mrh12). Glassio is free software under the [GNU General Public License v3.0](LICENSE), the
same license as Nuvio: use, study, change and share it under GPL-3.0; a modified version you distribute must follow the
license, including its source-code and notice terms. The license covers the code, not the Glassio name or logo in a way
that makes an independent build look official — see [TRADEMARKS.md](TRADEMARKS.md).
