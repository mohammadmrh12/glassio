# Glassio: privacy policy

Last updated: 2026-11-23. This covers Glassio from GitHub (`com.glasslauncher.tv`) and Glassio from Google Play
(`com.glasslauncher.tv.play`).

**In short:** Glassio has no account of its own, no ads and no analytics. The developer receives nothing from your
TV unless you choose to send a problem report, and you see all of it before it goes.

## What stays on your TV

- Your settings, your dock and icons, your Library and Continue Watching lists, your profiles.
- The sign-in tokens of the services you connect (Nuvio, Stremio, Trakt, Simkl, your Jellyfin server) and the keys
  you type in (TMDB, Unsplash, Pexels, Pixabay, football-data.org, API-Football, Philips Hue, Home Assistant, camera links). A password typed to sign in is sent to that service
  only and is not kept.
- The list of apps installed on the TV: it is what a home screen shows. It is never sent anywhere.
- A backup is a file on your TV (Downloads), made when you ask for one.

## What Glassio asks other services for

Glassio talks directly from your TV to the services whose content it shows. Each one sees your TV's network address,
as any website does, and what is asked for:

| Service | What is asked |
|---|---|
| GitHub (raw.githubusercontent.com) | Once a day, Glassio's own file of settings made for kinds of TV (`config/rules.json`). Nothing about your TV is sent; the TV checks the rules itself |
| The catalogs and add-ons you added (Stremio add-ons, Cinemeta), TMDB | Lists of titles, their pictures and details |
| Nuvio, Stremio, Trakt, Simkl (only when you sign in) | Your own lists and progress there, with your token. A profile's PIN set in Nuvio is checked by Nuvio: the digits you type go to it, and only a salted hash of the PIN it accepted stays on the TV. A PIN made in Glassio never leaves the TV |
| Your Jellyfin server (only when you connect it) | Its libraries, your progress and favourites there, and their pictures, with your token |
| Wikidata, JustWatch (with *Play opens the streaming app* on, or from the search) | A title's id and your country, to find where it can be watched and its page in a streaming app |
| Open-Meteo, OpenStreetMap Nominatim | The city you typed, for the weather, the place name and the prayer times (worked out on the TV from that place) |
| ESPN, football-data.org and API-Football (the last two with your key) | The leagues and days asked for, when a Matches widget is on the board |
| Yahoo Finance | The symbols you chose, when a Stocks widget is on the board |
| alquran.cloud, jsDelivr (the open hadith-api collections), ZenQuotes | The day's verse, hadith or quote, and the language, when a Words of the day widget is on the board |
| Unsplash, Pexels and Pixabay (each with your key), Bing and Windows Spotlight (Microsoft), Wikimedia Commons, the Cleveland Museum of Art (paintings), Apple and GitHub (aerial videos and their list) | Background pictures and videos, when you choose that source; for Pexels and Pixabay, the words you chose |
| wsrv.nl | Simkl's posters, resized |
| YouTube (oEmbed and thumbnails) | The artwork of a video playing in a music app |
| Hugging Face | A one-time download of the depth model for the clock behind a photo |
| GitHub (Glassio from GitHub only) | The latest release, to offer an update; an icon pack you choose to install (also F-Droid) |
| YouTube, Google Translate (Glassio from GitHub only) | A title's trailer, and its subtitles put into your language; YouTube links and playlists you add as videos |
| YouTube, SoundCloud (Glassio from GitHub only, only when you search) | The words you searched for |
| LRCLIB, NetEase Cloud Music, KuGou, lyrics.ovh (Glassio from GitHub only, only with *Lyrics* turned on, and only the sources left on under *Lyrics sources*) | The name, artist and length of the song that is playing, to find its lyrics |
| Philips Hue's discovery page (only when you search for a bridge) | Nothing but the request itself: it answers with the bridges on your network |
| Philips Hue, Home Assistant, your cameras, your other TVs | Only on your home network, only what you set up |

Glassio sends none of this to the developer.

## Permissions and what they are used for

- **Accessibility service** (optional, turned on by you): to notice the buttons of your remote and which app is in
  front (its name only), so the Home button opens Glassio, the remote buttons you choose do what you set, Recent apps
  lists the apps you used, Glassio comes back when you leave an app it opened, it waits while the TV asks you to allow
  USB debugging, and a camera, the doorbell, your widgets or an alert can show over another app. It does not read what is on the screen or
  what you type; what it notices stays on the TV, and nothing is collected or shared.
- **Notification access** (optional): to follow what a music app is playing (the song, the artist, its artwork) and
  show it. It stays on the TV.
- **Usage access** (optional): to list the apps you opened recently. It stays on the TV.
- **Display over other apps** (optional): for the camera and doorbell windows, and to open Glassio when the TV starts.
- **Photos**: to pick a picture from the TV as an icon or a background.
- **TV channels**: to show the rows other apps publish for the home screen.
- **TV access (ADB)** (optional, allowed by you on the TV's own question): used on the TV itself for things only
  its own shell can do, such as switching inputs or starting the screensaver.

## Problem reports (only when you send one)

Settings → About → *Report a problem* sends what you typed with: Glassio's version, the TV's make and model,
Android version, a short list of look and mode settings, the last lines of Glassio's log and the last crash.
Addresses, links, names, emails, tokens and keys are removed first, and the whole report is shown to you before
you press Send. It becomes a public issue at github.com/mohammadmrh12/glassio. A random number made for your
install, and your network address, are used by the relay only to limit how many reports one TV can send; they are
not published.

Problems Glassio finds by itself (the screen stopping, Android closing it, memory) are reported only if you allow
it (*Send problem reports*: ask, always or never). They go once a day, together, and carry how smooth each screen has
been (the share of slow frames while something moved) and how much memory and space the TV has. All reports from one
TV go to one issue, found by the random install number, which is kept by the relay only as a hash.

## Counting users (GitHub version only)

To know how many people use Glassio, the GitHub version tells Glassio's relay once a day that this TV is here: its
Glassio version and the TV's maker and model, with the random number made for this install. The relay keeps only a
hash of that number, keeps no network address, and keeps the country Cloudflare reports with the connection; nothing
about what you watch, open or set. Rows older than 120 days are removed. Turn it off in Settings → System → *Count this
TV*. The Google Play version does not count users.

## Children

Glassio is a home screen for a TV and is not directed to children.

## Deleting your data

Everything is on your TV: clearing Glassio's data or uninstalling it removes it. To have a problem report removed,
ask in an issue at github.com/mohammadmrh12/glassio/issues.

## Contact

github.com/mohammadmrh12/glassio/issues
