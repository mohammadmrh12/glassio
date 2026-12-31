# Glassio: privacy policy

Last updated: 2026-12-31. This covers Glassio from GitHub (`com.glasslauncher.tv`) and Glassio from Google Play
(`com.glasslauncher.tv.play`).

**In short:** Glassio has no account of its own, no ads and no analytics. The developer receives nothing from your
TV unless you choose to send a problem report, and you see all of it before it goes.

## What stays on your TV

- Your settings, your dock and icons, your Library and Continue Watching lists, your profiles.
- The sign-in tokens of the services you connect (Nuvio, Stremio, Trakt, Simkl, your Jellyfin server) and the keys
  you type in (TMDB, Unsplash, Pexels, Pixabay, Gemini, football-data.org, API-Football, Philips Hue, Home Assistant, camera links, network folders). A password typed to sign in is sent to that service
  only and is not kept.
- The Wi-Fi name and password you type for the Wi-Fi widget's QR code for guests: shown only as that code on your
  screen, never sent anywhere and never synced to another TV.
- The list of apps installed on the TV: it is what a home screen shows. It is never sent anywhere.
- A backup is a file on your TV (Downloads), made when you ask for one.

## What Glassio asks other services for

Glassio talks directly from your TV to the services whose content it shows. Each one sees your TV's network address,
as any website does, and what is asked for:

| Service | What is asked |
|---|---|
| GitHub (raw.githubusercontent.com) | Once a day, Glassio's own file of settings made for kinds of TV (`config/rules.json`). Nothing about your TV is sent; the TV checks the rules itself |
| The catalogs and add-ons you added (Stremio add-ons, Cinemeta), TMDB | Lists of titles, their pictures and details. In Glassio from GitHub, with *Source badges* (on from the start in a new install since 6.3) or *Details on posters* on, when Play starts the best source, or when you open a title's sources, your add-ons are also asked what sources there are for the titles on screen; what the best one is (4K, its size, the add-on's name) stays on the TV, never its address |
| GitHub, or the address of a badge pack you chose (Glassio from GitHub; wsrv.nl for a pack's SVG drawings) | Nothing about you: the pack's list and its pictures are downloaded |
| Wikidata, Cinemeta, Trakt, TMDB (*Details on posters*, the critics' scores) | The titles' ids, for their year, genre and scores |
| Nuvio, Stremio, Trakt, Simkl (only when you sign in) | Your own lists and progress there, with your token. A title you mark as watched is marked there too (*Watched on my accounts too*, on unless you turn it off). A profile's PIN set in Nuvio is checked by Nuvio: the digits you type go to it, and only a salted hash of the PIN it accepted stays on the TV. A PIN made in Glassio never leaves the TV. *Copy add-ons* sends the addresses of the add-ons you tick from one of your accounts to the other, only when you press Copy |
| Your Jellyfin server (only when you connect it) | Its libraries, your progress and favourites there, and their pictures, with your token |
| Wikidata, JustWatch (with *Play opens the streaming app* on, or from the search) | A title's id and your country, to find where it can be watched and its page in a streaming app |
| Cloudflare (`www.cloudflare.com/cdn-cgi/trace`, only with *VPN* in the menu or the TV info) | Nothing is sent: the answer says which country the TV's connection is seen from (with a VPN, the VPN's) |
| Cloudflare (`speed.cloudflare.com`: when you press *Internet speed*, and by itself once a week while *Measured by itself* is on and sources are used; never on a metered network) | Nothing is sent: the TV downloads for five seconds, 100 MB at most, and keeps the speed it measured, on the TV |
| Open-Meteo, OpenStreetMap Nominatim | The city you typed, for the weather, the place name and the prayer times (worked out on the TV from that place) |
| MET Norway (api.met.no), wttr.in | That city's place on the map (to about ten metres), for the weather: when you choose one of them as the weather's source, or when the chosen source doesn't answer |
| ESPN, football-data.org and API-Football (the last two with your key) | The leagues and days asked for, when a Matches widget is on the board |
| Yahoo Finance | The symbols you chose, when a Stocks widget is on the board |
| Google Gemini (Glassio from GitHub only, with your own key) | The words you wrote to describe *Your own widget*, and your language, once when it is made or made again; then the public address Gemini chose for it is read by the TV itself, with nothing of yours in it (a TMDB address with your TMDB token, as the rest of Glassio uses it). With *Translate the lyrics* on, a song's words and the language to put them in, once per song (the translation is then kept on the TV). Also with that key. **Working by themselves once a key is saved, each with its own switch (on from the start):** search words of three or more, once the typing has ended (*Search by description*); the names of the titles you saved or are watching, once a day (*Picked for you*); a finished game's teams, score and events (*A line by Gemini at full time*); a song's words (*Translate the lyrics*, above). **Only when you press or ask:** a series' name and the episode you stopped at (*Previously on*); a song's name, artist and words (*About this song*); Health's checks, memory and speed with names and addresses taken out (*Explain with Gemini*); and what you ask *Ask Glassio* or *Describe a look*, together with what it needs to answer and act: the names and current values of the settings it may change, your Hue rooms' and scenes' names, the names of the apps on the TV and of its inputs, the song playing and the title on the carousel, the names of the titles in Continue Watching, which services you are signed in to (never an account's name), how many cameras there are (never their names or links), the TV's model and the time, and the earlier questions and answers of the same window. Never sent: keys, tokens, passwords, addresses, camera or stream links, a profile's name. Answers are kept on the TV. With a free Gemini key, Google's terms let Google use what is sent to improve its products, and people there may read it (not so for keys of people in the EEA, the UK and Switzerland, or on a paid plan): see Google's Gemini API terms. |
| alquran.cloud, jsDelivr (the open hadith-api collections), ZenQuotes | The day's verse, hadith or quote, and the language, when a Words of the day widget is on the board |
| Unsplash, Pexels and Pixabay (each with your key), Bing and Windows Spotlight (Microsoft), Wikimedia Commons, the Cleveland Museum of Art (paintings), Apple and GitHub (aerial videos and their list) | Background pictures and videos, when you choose that source; for Pexels and Pixabay, the words you chose |
| wsrv.nl | Simkl's posters, resized |
| YouTube (oEmbed and thumbnails) | The artwork of a video playing in a music app |
| Hugging Face | A one-time download of the depth model for the clock behind a photo |
| GitHub (Glassio from GitHub only) | The latest release, to offer an update; an icon pack you choose to install (also F-Droid); while *Get apps* or the Store is open, the newest release and the picture of each app listed there, and the app you choose to install |
| YouTube, Google Translate (Glassio from GitHub only) | A title's trailer, and its subtitles put into your language; YouTube links and playlists you add as videos |
| YouTube, SoundCloud (Glassio from GitHub only, only when you search) | The words you searched for |
| LRCLIB, NetEase Cloud Music, KuGou, lyrics.ovh (Glassio from GitHub only, only while *Lyrics* is on, and only the sources left on under *Lyrics sources*. Since 6.3 a new install starts with it on: the lyrics button of the player or Settings → Music & app rows turns it off) | The name, artist and length of the song that is playing, to find its lyrics |
| Philips Hue's discovery page (only when you search for a bridge) | Nothing but the request itself: it answers with the bridges on your network |
| Philips Hue, Home Assistant, your cameras, your other TVs | Only on your home network, only what you set up |
| Your network folders (WebDAV, Home Assistant's media) | Only the folders you add: their file lists and the pictures and videos shown. A folder's name and password stay on the TV and go only to that folder's own address, never to another site it redirects to |
| Your Home Assistant (devices) | Linked by scanning a code and signing in on Home Assistant's own page (Glassio keeps a token Home Assistant issues for it, which you can remove in your Home Assistant profile), or with a link and token you type. Glassio reads your devices' names and states from it and sends it the commands you give (on, off, a level). When *Glassio in Home Assistant* is on (it turns on when you link by code): the TV is registered as a device there with its name, make, model and Android version, and tells it what the screen shows (home, an app, the screensaver, off), the app in front (in the Google Play build only "an app"), the title and artist that play and whether they play. When *What plays, on your phone* is on: that title, its progress and the playing app's name go through your Home Assistant to the phones you choose, as a notification (Home Assistant's app delivers it; for a phone away from home that passes through Home Assistant's and the phone maker's push services). Home Assistant's notifications to the TV show as a card, with the picture one names (read from your Home Assistant, or from the address given there, which never gets Home Assistant's token); its commands (play, pause, TV off, open an app) only run when you turn that on. Everything stays between the TV and your Home Assistant. |
| Your phone, on your home network (*Remote on your phone*) | The TV serves a remote page to a phone on the same network, at an address with its own code: the buttons you press and the words you type there go to the TV only. *New remote code* stops every earlier address. |
| TMDB, Trakt, Cinemeta (the carousel's *Comfortable* layout) | A title's id and your country, for its age rating, length, cast and the services it is on (TMDB, with your own key; where to watch comes from JustWatch through TMDB), and its score on Trakt or, in Glassio from GitHub, IMDb's from Cinemeta, while those are on |
| Wallpaper plugins you install (apps made for Projectivy Launcher) | Glassio asks a plugin on the TV for its pictures or videos and shows them. What a plugin itself sends or fetches is that app's own matter. |

Switching a VPN on from the menu, Glassio reads that VPN app's own screen through TV access (the TV's own shell) to find its connect button and press it with the remote's keys; nothing of it is kept or sent. Glassio's accessibility service never reads other apps' screens.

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
- **TV channels**: to show the rows other apps publish for the home screen, and in the Library what is in progress in
  Stremio Origin and the apps you choose (Continue Watching → *Sources*). It is read on the TV and stays there.
- **TV access (ADB)** (optional, allowed by you on the TV's own question): used on the TV itself for things only
  its own shell can do, such as switching inputs or starting the screensaver.

## Problem reports (only when you send one)

Settings → About → *Report a problem* sends what you typed with: Glassio's version, the TV's make and model,
Android version, a short list of look and mode settings, the last lines of Glassio's log and the last crash.
Addresses, links, names, emails, tokens and keys are removed first, and the whole report is shown to you before
you press Send. It becomes a public issue at github.com/mohammadmrh12/glassio. A random number made for your
install, and your network address, are used by the relay only to limit how many reports one TV can send; they are
not published.

Problems Glassio finds by itself (the screen stopping, Android closing it, memory) stay on the TV: they show in
Settings → System → *Health* and are never sent. Glassio does not count its users.

## Children

Glassio is a home screen for a TV and is not directed to children.

## Deleting your data

Everything is on your TV: clearing Glassio's data or uninstalling it removes it. To have a problem report removed,
ask in an issue at github.com/mohammadmrh12/glassio/issues.

## Contact

github.com/mohammadmrh12/glassio/issues
