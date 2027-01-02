# Changelog

What changed in each version of Glassio. Downloads: [Releases](https://github.com/mohammadmrh12/glassio/releases) · [العربية](docs/CHANGELOG.ar.md)

## 6.4.1-beta1 — smoother video screensavers, the TV's own screensaver back

- **Video screensavers stuttered on some boxes under a glass island** (#173, an onn 4K Pro): the video was copied for the island's glass all the time, also with no island
  on screen. Now only while glass shows over it. A box where the copies still make the video lose frames gets fewer of them, and if that isn't enough the glass lets the
  video show through, until Glassio starts again. The same for a video as the home screen's background.
- **"The TV's screensaver app" started Glassio's own videos** (#172, #171) when Glassio was registered as the TV's screensaver. Choosing it now puts the TV's earlier screensaver
  back, or the TV's default; so does turning *Glassio is the TV screensaver* off. Another type makes Glassio the TV's screensaver again. Needs TV access.

## 6.4.0 — a store in your dock, a tidier Library

- **Store** (GitHub version): a new icon in the dock with the apps of *Get apps* as cards with their own pictures, straight from their makers'
  pages: Nuvio and its forks, Stremio, Stremio Origin, Alder, SmartTube, Electric Eel and TizenTube. OK installs or updates, OK again cancels, and an
  app that is up to date opens. An app Google Play Protect blocks is left alone, and the card says so. Off: Dock & icons → *Store icon*.
- **Watched titles leave the Library's lists** (*Hide watched titles*, on; off: they stay with a tick), and marking a title marks it on Trakt, Simkl, Nuvio,
  Stremio and Jellyfin too, those you are signed in to (*Watched on my accounts too*, on). Taking the mark off takes back only what Glassio added.
- **Your add-ons' catalogs in the Library** as rows of posters, each with its own tab (*Catalogs in the Library*).
- **The Library's own look**: its glow and the glow's size are apart from the dock's, and the selected poster can have a thin border, white or in the poster's colour.
- **Recent apps**: an app you closed came back when the list was opened again, even after *Clean and speed up*. Fixed. Above the cards: the memory, processor and
  storage in use (System → *Memory and processor in Recent apps*).
- **At the top of the home screen** (each off at first): the network's name, the VPN while one is on, and the Bluetooth headphone or speaker that is connected.
- **Alder** (#167, by paulokwa): titles open in it, on the Alder profile that matches the Glassio profile.
- **Dutch** (#165, by okkies), the fifteenth language.
- **A profile's own SmartTube account** (#168): SmartTube opens on it. *Tell other apps the profile* sends a broadcast when the profile changes, for apps that
  want to follow it. The profile's number goes along to the Nuvio apps too; none of them reads it yet (asked of their developers).
- **A background video can play its own sound** (#163, Background video → *Video's sound*, off).
- **The trailer and poster screensavers repeat less** (#159): titles shown lately come last, also after a restart. The posters started with the same titles every time.
- **The posters screensaver slides slowly from left to right** instead of zooming (*Posters move*: Slide, Zoom or Off), and the glass over it moves along.
- **Adding a WebDAV folder on the TV did nothing** (#158): the window that asks for its name was closed with the one before it. The same fixed signing in with an
  email to Nuvio and Stremio, and a Nuvio server of your own.
- **The screensaver started seconds after a cold boot** when the TV's clock jumped (#169). Fixed.
- **A Home Assistant scene, script or button card can leave out its second line** (#166, the widget's options).
- A crash that is Android itself going down is no longer reported as Glassio's (#157), and a crash for lack of memory says what filled it (#162).
- **The chosen font** reaches the top bar and the widgets' numbers.
- **The dock went black inside a coloured rim during a slide** with *Shade colour* and *Blur on clear glass* on: its frosted middle took a black shade while the page and the
  rims took the picture's colour. Fixed.

## 6.3.1 — holding Home, pictures from Home Assistant

- **Holding Home (and the remote's own buttons) stopped after an update** (#154): where Glassio's *Home button service* had been
  turned on by hand, Glassio couldn't put it back once the TV dropped it, and said nothing. It turns itself on again through the
  TV's own access; on a TV without that, a card says it is off, and OK opens the place to turn it on. *Hold Home* in Settings →
  System says it too.
- **Pictures in Home Assistant's notifications** (#153): `image` in a notification's data (a path of Home Assistant's, like
  `/api/image_proxy/…` or `/api/camera_proxy/…`, or a full address) shows above the words, in its own shape, also over other
  apps and the screensaver. When it can't be loaded, the card comes with its words alone. The same for the event `glassio_notify`. Off: Smart home →
  *Alerts and cards* → *Their pictures*.
- **A film finished in another app came back as "paused" on Trakt or Simkl**: with *Sync Library, likes and Continue Watching* on, the place
  Glassio put on those accounts for a title watched elsewhere stayed there after the title was finished or removed. It is taken off now, and a
  Continue Watching source that is switched off lets its titles go.
- **The Library's menus are on the menus' glass** and read the posters behind them. With a Gemini key (GitHub build): *About this movie* /
  *About this series* there tells what it is about, who made it and plays in it, its details and its ratings.
- **Smoked glass**, a new look for the badges and scores (a grey plate with a deeper line), and Comfortable's *Watching* badge stands beside the progress bar.
- **The Library has tabs** under its heading: All, Movies, Series, then one for each of your lists (Continue Watching, Saved, Nuvio, Trakt, the platforms' rows…).
  ◀ ▶ choose and the one chosen is remembered; ▲ from the first row goes to them. Off: Continue Watching & Library → *Tabs*.
- **Watched**: a title's menu marks it as watched (a tick on its poster and card; pressed again it comes off). One in progress leaves Continue Watching.
- **The carousel has a three-dots button** (Carousel → *More button*): the same list a title has in the Library, with every app and platform it
  opens in, its sources, trailer, *About this movie / series* and Watched. The search's list has *About this* and Watched too.
- **The genre on a poster** is the title's main one (TMDB's first where you have its key), not the first of an alphabetical list, which made nearly
  everything "Action". *Writing* → Grey draws the line and the scores softer and heavier.
- **Home Assistant**: what plays in Nuvio Legacy shows in the phones' live notification (a tap opens the remote, Play / Pause works) and in the TV's
  sensors; the group *Tell Home Assistant* moved into *What plays, on your phone* → *Events for automations*.
- **Weather source** (Look, menu & widgets → Weather → *Source*): Open-Meteo, MET Norway or wttr.in, none with a key; one that doesn't answer
  hands over to the others. The weather comes back within seconds once the network is back (it waited up to a quarter of an hour, so a TV
  that started before its network showed none that long), and it is kept fresh for the screensaver, the background's info and the widgets too.
- **Nuviofy** is one of the apps titles open in, and in *Get apps*.
- **Holding volume keeps changing it** (#155, System, off): on a TV where a held volume button moves one step while the Home button service is on
  (Android's own key filter does that), Glassio reads the remote through TV access and makes the other steps.
- A crash's report says what Glassio held when it closed: its threads by kind, memory, open files and the log before it (#156).

## 6.3.0 — your photos on the screensaver, an account for each person

- **A new start:** a new install opens with the setup Glassio's maker uses: the *Comfortable* carousel with badges, Play
  starting the best source, the widgets' row above the dock, a calmer glass in the picture's own colour, and the Comfortaa
  font. **A TV that has Glassio already keeps everything as it is.** For this look there: Settings → Look, menu & widgets →
  *Use a theme code* → `GL3-HM15R`; badges and Play have their own switches, below.
- **Photos on the screensaver** (Type → *Photos*): your own pictures, sent many at a time from the phone page, your
  favourites, a network folder, or any of the photo sources (Bing, Windows Spotlight, paintings, Unsplash, Pexels…). Each
  stays as long as you say, with a slow zoom; upright ones are shown whole, and the first one is there at once. ◀ ▶ step through them, OK hides or shows the
  words, hold OK keeps one among your favourites. Settings → Background & screensaver → *Screensaver photos*.
- **Badges for every title** (Settings → Carousel → *Source badges*; on in a new install; GitHub version): under a title, what its best
  source is: 4K, Dolby Vision or HDR, REMUX or WEB, the sound, the size, the add-on. Glassio finds it by itself while the
  title shows, and the next titles' ahead. Seven looks of Glassio's own (one see-through, with nothing behind the words), 31
  ready ones from the badge packs people made for Nuvio (thanks to FR-Badges and nuvio-badge-kit), or any pack by its link,
  from the phone too. Each badge on or off, under the year and genre, right above Play, or beside the platforms. Your Stremio add-ons are asked about a title once every two days; only what the source
  is stays on the TV, never its address.
- **Details on the Library's posters** (Settings → Continue Watching & Library → *Details on posters*; off at first): the
  badges at the top, and the genre, year and rating in one line, or the scores of IMDb, Rotten Tomatoes, Metacritic, Trakt
  and TMDB side by side. Each of them on or off by itself.
- **Set up with your phone:** one scan on the TV's first page, and your phone shows every step with a tick that comes by
  itself: TV access, the Home button, the home app, the screensaver, starting with the TV, music, your accounts and the look.
  *Set up everything* does five of them in one press. Later too: *Manage from phone* → System → *Set up this TV*.
- **The right source for your TV** (Settings → Accounts & profiles → *Play and sources*; GitHub version, with Stremio or Stremio Origin on the TV):
  - *What Play does* is your choice: it opens the title's page (as before), starts the best source at once (a new install's way),
    starts what the app itself picks, or shows all of them in a list and you pick one. The list is there any time: hold OK on Play → *Sources*, the same on a title
    in the Library, and *Sources* among the places of a title in the search.
  - **Stremio Origin** plays the very source too. It starts one only for a device it knows: the first time it shows four digits,
    and you type them in Glassio (or beforehand: *Link Stremio Origin*). Without that, Play opens its own page for the title.
    What it picks itself goes on from where you are: sign in to Stremio in Glassio too, which is how Glassio knows your place.
  - The best one is found while you look at the title: the resolution first, then Dolby Vision or HDR, the kind of release, the
    bitrate and the sound. What comes last: the file of another episode or film, one your service still has to download, one this
    screen can't show, one your internet can't carry, and one dubbed into another language.
  - Your internet's speed is measured by itself once a week (it has its own switch), or when you press *Internet speed*. The
    resolution, the largest file, the sound's language or the add-ons' own order are yours to set.
  - It plays a film, the episode you are at, or the first one of a series you haven't begun. The Nuvio apps take no source from
    outside and pick it themselves; Nuvio Legacy, when it was closed, asks who is watching first. (The version on Google Play
    opens Stremio's page.)
- **Continue Watching from your apps** (Settings → Continue Watching & Library → *Sources*): an app that gives the TV a list of
  what you are watching (Stremio Origin, Netflix and others) can be in the Library's *Continue Watching*, each by its own switch;
  Stremio Origin's is on from the start. OK goes on in that app, and *Remove* keeps a title off the row until you watch it again.
- **The search tells of the title you are on:** its scores, year, length and genre beside its row's name, and its best source's
  badges, as in the carousel (*Details of the selected title*).
- **Titles open in the app you chose:** one watched in Nuvio could open in any other app made from Nuvio's code, and a series
  could open in Nuvio Legacy as a film with the same number, or stop at its page instead of playing.
- **Copy add-ons** (Settings → Catalogs & add-ons): from Nuvio to Stremio, from Stremio to Nuvio, or from one profile to
  another, with Nuvio's plugins. You see what is new there and choose; nothing there is changed or taken out.
- **An account for each person:** every profile signs in to its own Trakt, Simkl and Stremio, and syncs them by its own
  switch. The profile you had keeps its sign-ins; the others sign in to theirs.
- **Your accounts are safe from Glassio** (please update if you use Simkl, or the sync between accounts):
  - Taking a title out of the Library could wipe its watched record and your rating on Simkl, and saving one you had
    watched moved it back to *Plan to watch*. What you watched or rated stays now: a watched title taken out of the list goes
    back among the watched ones, one you only rated stays in it (Glassio says so), and ♥ never replaces a rating of your own.
  - With *Sync Library, likes and Continue Watching* on, a film you watched leaves Trakt's and Simkl's lists by itself, and
    the sync then took it out of your Nuvio Library too. Only what you take out in Glassio or Nuvio goes from the others now.
  - Saving a title wrote your whole Nuvio Library back, its first 2,000 titles at most. Titles are added and removed one by
    one now. Trakt's lists are read whole (they stopped at 100 titles), and a list that comes back empty or half empty by a
    service's mistake removes nothing.
- **Arabic and Persian read right:** a sentence with a name in Latin letters or a number in it stood in the wrong order on
  every page. Names that slide by start where they are read from.
- **The TV's language everywhere:** synopses, trailers' subtitles and the doorbell's words follow it until you choose another.
  Genres, the states of Home Assistant's devices, what a remote button does, the sync's notes and the phone page's answers
  come in it too, and dates are written the way each language writes them.
- **The carousel:** the scores and the cast are there as you turn to a title, a long Arabic synopsis no longer cuts the platforms'
  row in half, the titles and their details come by themselves when the internet is back after a start without it, each title
  keeps its time with the pictures it has, and a service with several plans shows once.
- **Glassio's short messages over other apps:** what a remote button did, that the TV goes to sleep in a minute and the like now
  show while you watch something, also on Android 13 and newer, where the TV held them back (with the Home button service on).
- **Menus:** a long name or value slides by on its row (it broke over three lines), and a list always shows whole rows.
- **The island over photos and posters** takes your theme's glass, with the picture behind it, and follows its slow zoom (it was black).
- **Numbers** are written in English digits in every language, and an app that gives wallpapers says so in the photo sources.
- Settings → System → Health measures your internet speed and says what this TV plays (4K, HDR10, Dolby Vision, AV1).
- **The Library:** a title saved from the search shows once, and *Picked for you* leaves out what you already have.
- Trakt signs in at its new address; the old one, which earlier versions use, closes on 1 February 2027.
- **Comfortaa** among the fonts, and theme codes that start with `GL3-`; older codes still give the look they were made for.
- The tour shows what is new since Glassio 6, the newest first.

## 6.2.0 — more Home Assistant, fonts, Get apps

- **Home Assistant cards:** a room (how many lights are on, its warmth and humidity, a door or window open; OK turns all
  its lights off or on), a player with its artwork (◀ ▶ tracks, ▲ ▼ volume), low batteries, and your scenes as a row of
  buttons. Every card is laid out by its size, with how long ago a thing changed and a number's last day as a line. Home
  Assistant has its own row in the widget store.
- **Smarter alerts:** above or below a number (warmth, power), a battery under 20 %, a door or window left open for some
  minutes (Settings → Smart home → Alerts and cards → *When each one alerts*). A sound for each kind of alert (door,
  motion, doorbell, alarm…) with its volume, quiet hours, and the alert read aloud.
- **Fonts:** six to choose from (Inter, Manrope, DM Sans, Outfit, Figtree, Readex Pro), or your own .ttf / .otf from the
  TV's storage or sent from the phone page, used everywhere Glassio writes. *Text size* makes all of it bigger or smaller,
  and Bold text works with your own font.
- **Get apps** (Settings → System, and under *Open titles in*): Nuvio, Nuvio Legacy, Nuvio Arc, Nuvio One, Nuvio + IPTV,
  Stremio, Stremio Origin, SmartTube, Electric Eel and TizenTube from their makers' own pages, the right file for the TV,
  installed and updated through TV access. Choosing an app under *Open titles in* that isn't on the TV installs it. *Change
  icon* can install icon packs.
- **Apps signed in with your account:** a Nuvio app (official or a fork) or a Stremio app is signed in with the account
  Glassio has, by reading its sign-in QR code (TV access); an app installed from Get apps is signed in straight away. A
  Stremio app gets a session of its own, so signing out there leaves Glassio signed in.
- **Stremio Origin** opens your titles (Open titles in, Search, Continue Watching).
- **Names that slide:** a widget's name or a Settings row cut with dots slides by while it is selected.
- Glassio's own dock icons have smoother edges; Recent apps shows the apps used lately when none are open (#151); alert
  cards have smaller corners.

## 6.1.0

- **Network folders:** pictures and videos straight from a folder on your NAS, PC or home server over WebDAV (with a name
  and password when it asks for one), or from Home Assistant's media library: nothing is copied to the TV. Their pictures
  can be the background, their videos join your own videos for the background and the screensaver. Settings → Background
  & screensaver → Network folders. The password only ever goes to the folder's own address.
- **Buttons over your background:** a settings button and an arrow above the dock, over your photos, your videos and a
  wallpaper plugin's pictures, in your theme's look; each one on or off (the menu's Background page and Settings). A button
  switched off is gone, not only skipped. Hold OK on them to keep the photo among your favourites.
- **Wallpaper plugins:** a plugin that gives videos (AerialViews+) is listed with the video collections, and one that gives
  pictures with the photo sources.
- **The menu's Background and Screensaver pages:** *Videos* is now *Sources*, at the top.
- **Shades:** above 100 % the extra shade gathers under the carousel's writing and a little under the dock; *Shade colour*
  now also tints the shade that stays still while the pictures slide, and the dock's glass during a slide (it went dark).
- **Portrait cameras keep their shape** (#150): the camera pop-up takes the picture's own shape, and multi-view and the
  menu's camera show it whole.
- **Any Nuvio fork opens your titles:** an app that takes Nuvio's links is found by itself, under its own name.
- **Smoother slides:** the glass does less work while the carousel moves (its shades worked out once a pixel, the rim's
  direction from the shape). On a Google TV Streamer with every icon bending, a slide's frames went from about 51 to 35 ms.

## 6.0.1 — fixes

- **Glassio no longer closes at start with some wallpaper plugins' videos:** a video in the DASH format (.mpd) made the
  player fail while the home screen was being drawn, at every start. DASH videos play now, and a video in a format Glassio
  has no player for is passed over like any video that fails (background, screensaver, cameras).
- **Apple's video collection is whole again:** its list was renamed at its source, so only the older, smaller list came.
- **Wallpaper plugins:** a plugin that can't be started says why in the log and is asked again less and less often (it was
  every three minutes); one that only answers Projectivy says so.
- **Play build:** the words about the accessibility service show by themselves the first time Glassio opens.
- Restoring the GitHub build's settings into the Play Store's build works (the store's signing key was read wrong).

## 6.0.0 — Home Assistant, a remote on your phone, a comfortable carousel, wallpaper plugins

- **Home Assistant, linked by a code:** Settings → Smart home → *Link Home Assistant* shows a QR code; scan it, sign in on
  Home Assistant's own page, and it is linked: nothing to type. (The setup's keys page has it too.)
  - **Your devices:** lights, switches, the thermostat, blinds, locks, sensors, scenes and scripts as widgets (Widget store →
    Shortcut → *Home Assistant device*), as remote buttons, and on a *Home* page in the menu. OK does a device's main thing,
    ▲ ▼ change a light's level, a temperature or a blind; a lock never unlocks by OK alone.
  - **Alerts and cards:** a card over any app when a device you choose changes (a door opens, motion, someone comes home),
    and cards your own automations send to the TV.
  - **The TV in Home Assistant:** it appears as a device with what it shows and what plays, takes commands (play, pause,
    open an app, the screensaver, TV off) when you allow it, and gets a page with its remote in Home Assistant's sidebar.
  - **What plays, on your phone:** a live notification through Home Assistant's app with the title, its progress and Play /
    Pause, Next and TV off; a tap opens the TV's remote.
- **A remote on your phone:** a page the TV itself serves on your home network: a touch pad (swipe to move, tap to select),
  volume, Play, Back, Home and power for the whole TV, and typing on the TV with the phone's keyboard (tap the TV's name).
  Settings → Smart home → *This TV in Home Assistant* → *Remote on your phone*.
- **The carousel's Comfortable layout:** a larger logo, one line with the rating, year, age rating, release date and runtime
  or seasons, the synopsis, the cast with their pictures and the services a title is on. Choose its style, one of six places
  or a rotating one, each part of the line, the synopsis' length, the cast's pictures and only your own platforms
  (Settings → Carousel → *Layout* → *Comfortable's look*). Trakt's score can stand beside TMDB's (and IMDb's in the GitHub
  version). Compact is the carousel as it was, and stays the default.
- **Shades:** how dark the carousel's shades are, and black or each picture's own dark colour (Settings → Carousel).
- **The carousel's choices in the menu:** with Title backdrops chosen, the menu's Background page lists them.
- **Wallpaper plugins:** plugins made for Projectivy Launcher work in Glassio: a plugin's pictures are a source of Photos,
  its videos a collection of Videos (Settings → Background & screensaver → *Wallpaper plugins*). Over a picture of a film or
  series: Play, the Library's +, Trailer, the plugin's settings and the next picture, as the carousel's buttons.
- **Fixes:** restoring the GitHub version's settings into the Google Play version failed for a store install; a crash in the
  search for other TVs (#148); match alerts set to Off kept coming with two Matches widgets (#146).

## 5.9.0 — Prayer in the menu, All apps, widgets that open your apps

- **Next prayer in the menu:** a line under the time and weather with the next prayer and the time left to it, for the
  weather's city (the menu's *Add more* → *Next prayer*, or Settings → Look, menu & widgets → Menu items).
- **All apps:** a menu row that opens the Apps folder with every app on the TV (*Add more* → *All apps*).
- **A widget opens your app** (#115): the weather, prayer times, clock, date, calendar, stocks and TV info widgets can
  open an app you choose when you press OK on them, a prayer app or a weather app for example (hold OK on the widget →
  *Opens an app*). It works on the board, in the row above the dock and over other apps.
- **Fixes:** the Prayer times widget cut off its last prayer in a smaller row or with larger writing; it now shrinks to
  fit (#115). With the dock open on its second row, going left or right to the widgets showed them cut to the dock's
  size; the dock now folds. After Home from an app in the dock's second row, Down from the carousel opened the dock; it
  now goes to the first row.

## 5.8.0 — A mouse, Glassio's keyboard, trailers and songs

- **A mouse or an air mouse** (#141): a click opens what is under the pointer, the right button is Back (also on the
  screensaver, which a real move or a click ends), and the wheel moves like the remote's arrows. The pointer resting on an
  app in the dock or on the carousel selects it. Pushed against the top of the screen the menu opens, against the bottom
  the dock's other rows and the Library, and resting at the sides the dock moves. Each is its own switch
  (Settings → System → Touch: *Pointer selects*, *Screen edges*, *Mouse wheel*); the remote works as before.
- **Glassio's keyboard:** the TV's own keyboard takes only the remote. A click in the search, Ask Glassio (GitHub
  version) or any place to type now opens Glassio's own keyboard, which takes the mouse's clicks and the remote's arrows:
  English, Arabic, Persian and Russian letters, numbers and symbols. Its small keyboard key goes back to the TV's
  (Settings → System → Touch → *Glassio's keyboard*).
- **Hide everything during trailers** (#143): only the trailer stays on screen, any size; an arrow (or the mouse) brings
  the rest back. Off, as before, nothing hides (Settings → Carousel → Trailers).
- **YouTube songs by name** (#140): a song playing in SmartTube, YouTube or another YouTube app shows as the song and its
  artist ("The Weeknd - Blinding Lights (Official Video)" → *Blinding Lights* by *The Weeknd*), only when the video says
  it is music. Its lyrics are found by the video's own length, so a music video's long intro no longer puts them out of
  time (Settings → Music & app rows).
- **Home goes to the first slide** can be turned off: the Home button then leaves the carousel on the title it shows
  (Settings → Carousel).
- **Dock glass behind the floating icons:** the dock's glass, in its style and your colour, as a band behind the icons
  (Settings → Dock & icons → Floating icons → Their look, and the menu's Themes page).
- **Apple Music for TVs** (#145): the unofficial Apple Music client counts as a music app.
- **Fixes:** a crash with a music app whose session had no name (#144); Gemini's long answers are larger and read with ▲ ▼
  (#142); lyrics: a busy lyrics service no longer counts as "no lyrics" for a day; the carousel stood still while the
  dock was selected on a TV that had once been on Performance or Lite and then on Quality or Balanced (its *Where* was
  left on *Only on the carousel*): those modes now set it back, and the update puts it right once.

## 5.7.0 — Widgets one at a time, Wi-Fi for guests, Swedish

- **Your own widget, one at a time** (GitHub version): a widget of photos, films or series shows one at a time on the
  whole widget, turning by itself (on by default; *Turns by itself* and *Every* in its options). A film or a series shows
  its wide picture with its name, year and rating, and OK opens it in the app you chose for titles. Photos from Bing's
  daily pictures, and from Pexels, Pixabay and Unsplash with your own keys. A code from a source can show as an emoji or a
  word (the weather as ☀️ ⛅ 🌧️). Pictures given as a path on the source's own site now show (Bing's came up empty).
- **Widgets from both ends of the dock** (#73): ◀ past the dock's first app or ▶ past its last opens the widgets, each its
  own switch, **both off unless you turn them on** (Settings → Look, menu & widgets). With the strip dock it no longer
  goes round at that end. Opened with ▶, ◀ at the board's left edge goes back too, to the app you came from.
- **Wi-Fi for guests** (#73): the Wi-Fi widget shows a QR code your guests scan with a phone's camera to join; OK shows it
  large. Its name and password are typed once (in the widget's options or from your phone) and stay on this TV. New size:
  Large.
- **Clean and speed up in Recent apps** (#120): ▼ under the apps; everything else there works as before.
- **Swedish** (#136): Glassio in fourteen languages.
- **Fixes:** a remote's OK could be learnt as another button by mistake, so every OK did that button's job instead
  (#137): OK, the arrows, Back and Home can't be given another job any more, and a TV stuck that way is put right by the
  update. Problem reports now say which buttons have which jobs.

## 5.6.0 — Ask Glassio, your own widget, thirteen languages, clean and VPN

- **Ask Glassio** (GitHub version, with your own free Gemini key): say what you want in your own words, typed or with the
  remote's microphone. It changes settings (about a hundred of them: the look, the dock, the clock, the carousel, the
  screensaver, widgets, performance…), opens apps and Glassio's screens, plays music, sets the sleep timer, switches
  the VPN, dims the Hue lights, continues a title and finds a film from a description. It says what it did, with Undo,
  and you can go on in the same window ("smaller still"). Menu → Ask Glassio. *Describe a look* builds a whole look
  from a sentence.
- **Your own widget** (#110): describe it in a few words ("the dollar in dinars", "next rocket launch", "films in
  cinemas") and Gemini designs it from a public source; Glassio reads that source itself and draws it in its own glass:
  values with their change and a day's graph, or a list as posters or lines. ✨ in the board's head.
- **More with your Gemini key:** a song's lyrics translated under each line; search by a description ("a heist film in
  space"); *Picked for you* in the Library; *Previously on* for a series; *About this song*; a line at the end of a
  match; Health explained. Each has its own switch. Without a key nothing is sent anywhere.
- **Clean and speed up** (#120): clears every app's cache and closes what runs in the background, never what is
  playing. In the menu, as a widget, and in Settings → System.
- **VPN** on and off from the menu, with the country it puts you in; network and Bluetooth in TV info; widgets for
  Wi-Fi, Bluetooth, VPN and Clean. *Add more*, the menu's last row, switches any row of the menu and any line of its top.
- **Thirteen languages:** Italian, Japanese, Hindi and Malay are new; the other languages were read through and
  corrected; texts put together from parts are translated too; the phone page is in the TV's language (right to left in
  Arabic and Persian); the weather's words in your language (#112).
- **Setup:** a language page first, with "Hello" in each language, and a page with every key (TMDB, Gemini, photos and
  videos), a QR code to where each is made.
- **Glass:** *Blur on clear glass* for Still and Dynamic Glass, *Sheen* for any dock, and every icon can bend the picture
  at its own edges (off by default: heavier).
- **Widgets:** the board's picture is exactly the carousel's; *Row above every app* over your own background; each alert
  stays on screen as long as you choose; two matches side by side; ▶ from the strip dock's last app opens the board when
  that app is the Widgets icon (#73).
- **Privacy:** Glassio no longer counts TVs or sends anything by itself; a report goes only when you send it.
- **Fixes:** the Home key closed Glassio on some TVs (#127); a Fire TV froze for seconds over the catalogs; the very first
  start waits less for the app list; *Starts after* also sets the TV's own screensaver time; the glass rims no longer
  flatten during a slide with blur on clear glass; Ping pong and Blocks play fairer.

## 5.5.0

- Fixes bugs and optimizations.

## 5.4.0 — widgets on the screensaver, new widgets, clearer writing

- **Widgets on the screensaver** (#73): *▼ on the screensaver* → Widgets brings your row of widgets up over it. Use them
  with the remote (◀ ▶ OK), play a game right there, and OK on a camera shows all the cameras (multi-view). Back closes it.
- **New widgets** (#73): **Ping pong**, **Blocks** (falling blocks), **News** (headlines in your language, a topic or your
  own feed) and a **Photo frame** (your pictures or favourite photos). The weather shows the **next five days** (Wide and
  bigger). Games can be played over any app (*Games over other apps*).
- **▶ past the dock's last app opens the board** (#73), and the widgets row can show on the screensaver (*On the
  screensaver*).
- **Clearer widgets:** *Solid writing* (bolder, brighter, a light shadow under it) and a larger *Writing size*, both on
  by default; Apple-like *Widget lettering*; *Board size* and *Row size* are set apart.
- **The island:** ▲ on the screensaver always opens it, also with no song (the time, the date and the weather); Play there
  starts the music app you played last where it left off. Its glass no longer stretches the video into lines.
- **Tablets:** Glassio can be used by touch (taps, long presses, swipes for the carousel, the menu, the Library, the dock,
  photos, videos and the screensaver). *Touch* in Settings → System.
- **Lighter on small TVs:** the depth effect is off in Performance and Lite; the widgets row is built a card at a time with
  flat glass; a live camera on the board plays only while it is selected.
- **Fixes:** a screen that stopped for seconds on a Fire TV when an app was installed (#89); a GPU hang over a video turns
  the glass over it see-through once (#81, #82); the API cache comes back when the TV empties it (#83); memory reports
  say what used the memory (#85); the large clock stays with the widgets row; *24-hour clock* is always in Settings
  (and in the menu's Screensaver page), and AM / PM is smaller than the hours on every clock.

## 5.3.0 — widgets everywhere, new widgets, live alerts

- **The widgets row above the dock** (#73): with the Widgets icon selected, your widgets stand in a row above the dock,
  with their own order (hold OK: move one, its options, or take it out; ＋ adds more). It is on by default (the icon's
  menu, or *The icon shows*, switches it to the board).
- **Widgets over any app** (#73): the Widgets remote button in another app, or over a screensaver, shows the row's
  widgets over it for a quick look (*Over other apps*; needs the Home button service). Back closes it.
- **Widgets on the home screen:** two small widgets pinned at the top (a clock, the weather, stocks, prayer times,
  matches, a live camera…), or two of the board's picked for you every few minutes (*Change them by themselves*).
- **New widgets** (#72): **Prayer times** worked out on the TV for your city (15 methods, an alert at the time or
  before), **Matches** with live scores (ESPN without a key, football-data.org and API-Football with your own keys;
  football and other sports), **Stocks**, and **Words of the day** (a verse, a hadith or a quote; OK shows the next).
- **Live alerts** for goals and prayer times, over any app, in your theme's look. Off until you turn them on (menu →
  Widgets, or Settings → Look, menu & widgets → *Live alerts*).
- **Settings:** *Look & menu* is now *Look, menu & widgets*, with every widget setting in one group, and all of them in
  the menu's Widgets page too. *Moving widgets* (all, only the selected one, or none) follows the performance mode.
- **YouTube videos with sound** in the screensaver (Discussion #63); ◀ ▶ change the volume in the screensaver's menus.
- **Fixes:** the Continue Watching cards never under a page above the dock; a pinned camera plays only while it is
  seen; low-memory reports only when Glassio was on screen (#71); Home closes the widgets' board.

## 5.2.4 — a quicker start on slow TVs

- **A quicker start on slow TVs:** Glassio's fonts are read ahead in the background; read the first time a screen
  drew, they held the screen for seconds at the start on some TVs.
- **Clearer reports:** a report of Glassio not answering shows where the screen itself was stuck (it could show
  another part of Glassio instead).

## 5.2.3 — widgets on by default, clearer reports

- **Widgets are on by default:** their icon in the dock and their row in the menu (Settings → Look & menu → *Widgets*
  turns them off).
- **Health's reports:** only problems since this version was installed (at the first start of a new version, old
  crashes kept by Android came up as new), each with when it happened and on which version; where the screen was stuck
  when Android gives no trace; the profile line reads "profile #N · M known".
- **Settings for this TV** (Settings → System → Health): on a TV with less than 3 GB set to Quality or 4K videos,
  *Use Recommended for this TV* brings it back to what it holds (and the screensaver to 1080p), with a word on screen
  once after Glassio was closed for memory or for not answering.

## 5.2.2 — Glassio opens when the TV starts

- **Open Glassio when the TV starts** (#65): after the TV was fully off, the Google TV home could stay on screen (or
  Glassio came late) on TVs where Android holds back an app opening itself at start. The Home button service now opens
  Glassio when it comes up in the TV's first minutes.

## 5.2.1 — a fix for the widgets over a video background

- With a video as the background, the widgets' board came and went and a frozen frame of the video showed instead:
  the paused video was drawn over the board. Now nothing of the video is drawn while the board is up, and it plays on
  when the board closes.

## 5.2.0 — widgets, app-opening animations, Glassio watching itself

- **Widgets** (#56; Settings → Look & menu → *Widgets*, its icon in the dock and a row in the menu): a board of
  widgets over the home screen, or as the home screen itself (*Widget home*). Clock (digital or with hands, any city),
  today, calendar, weather with a sky that moves, now playing with its buttons, bars and progress, a live camera
  (heard while selected), Hue rooms (OK, then ▲ ▼ for the brightness; scenes in its options), TV info, notes, a
  countdown, apps, one-tap shortcuts, the carousel's titles turning by themselves, and games with four levels (Snake,
  2048, Tic-tac-toe, Memory, Breakout). Five sizes on a fixed board; a widget takes a smaller size when its own
  doesn't fit. The top bar's icons (Library, menu, search, picture, look, add, Settings, your profile) show when ▲
  reaches them. Behind them: the wallpaper blurred, your own picture from the phone (QR) or a ready one, blurred or
  not. One look and colour for every widget from the top bar.
- **Opening an app** (#57; Settings → Look & menu, also in the menu's Themes): like the carousel's slide (the default),
  like a Mac's dock, zoom, fade, an old TV switching off, a 3D flip, retro pixels, or a different one each time.
- **Health** (Settings → System → *Health*): Glassio checks itself (the Home button service, TV access, music access,
  the home app, memory, a screen that stops answering) with a fix for each, offers a short report when something goes
  wrong (asked first, or always, or never), starts in a safe mode after two crashes in a row, and on the GitHub build
  can adjust its own performance settings, each undoable.
- **Sound on the screensaver** (#63): the videos' own sound and music of your own under them (sent from the phone or
  the TV's music), in Settings and the screensaver's held-OK menu.
- **Loop this video** stays on that video until you turn it off: ◀ ▶ visit others and it comes back after them, and
  the screensaver and the background start on it (#55).
- **The menu's rows can be moved:** hold OK on a row, ▲ ▼, OK puts it down.
- **Get the key:** every place that asks for a key (TMDB, Simkl, Unsplash, Pexels, Pixabay) links to that service's
  page, on the phone page and as a QR code on the TV.
- **Unneeded apps:** more for TCL and Fire TV.
- **Hue:** a room changed from a widget or the remote no longer stops the screen's colours everywhere (only that
  room's lights, for Off or a scene); its brightness changes the colours' brightness while they follow the screen;
  the widgets follow the bridge's own news (a change from the Hue app shows at once).
- **The language follows the TV** when you never chose one (Settings → System → Language → *Automatic*).
- **Smoother and lighter:** live cameras start faster with less delay and decode no sound unless heard, Hue commands
  spaced as Hue asks, fewer frames drawn at rest on the board, and many fixes from a review.

## 5.1.0 — favourite photos, loop a video, a tidier menu and settings

- **Favourite photos:** with Photos as the background, *Favourite this photo* ♥ in the menu's Background page keeps
  the photo on screen (a copy on the TV, so it stays whatever the source does). *Only favourites* plays just them;
  Settings → Background & screensaver → Photos → *Your favourites* shows each one now or takes it out.
- **Loop this video** (#55): hold OK on a video of the screensaver (the menu that asks), and it plays again and again
  until ◀ ▶ or the screensaver ends. On the screensaver's own screen and with One player.
- **The menu's Background and Screensaver pages, in order:** where the background comes from first, then its clock,
  then what shows over it; the screensaver's own choices on its page; the videos (collections, words, your videos,
  shuffle, quality, Lock & release) on one *Videos* page that both open.
- **Settings → Background & screensaver** is a short page now (29 rows instead of about 90), with pages for the
  background video, photos, the large clock, the info, the videos, what shows on the screensaver and trailers.
- **Ask for the PIN → When changing profile** (#62): a profile's PIN only when you change to it, never when the TV
  starts or wakes on it.
- **Fixes:** *Play one video only* kept playing one video after *Plays* was set to all of them (#55); One player stood
  still on a kept video (with *Only locked videos* on, on every video); *Keep this video* / *Don't show it again* in the
  menu could act on the video before; hiding a video no longer starts the background over from its first video, and
  showing it again brings it back; *Same video as the screensaver* finds the video by its id (several of Apple's share
  a name); *Delete saved videos* no longer leaves the background black; a screensaver video that recovers isn't
  skipped, and a looped one that fails no longer freezes it; the background tries again when the network is back;
  the Videos page's *Shuffle* also counts for My videos on the background; the menu's *Starts after* has Settings'
  times; the menu's long pages always show whole rows.

## 5.0.0 — floating icons, one colour for the look, clocks, a sleep timer

- **Floating icons** (Settings → Dock & icons → *Floating icons, no dock*, off by default; also in the menu's Themes):
  the dock as one row of icons standing on their own, with no dock behind them. Square, round, a wider rectangle, or
  the logo alone; their size and the room between them, a sheen, a small move up and sideways. *Plates*: the theme's
  own glass, or plain in your colour. *As many as fit* fills the row from edge to edge.
- **One colour for the whole look** (Settings → Look & menu → *Colour*): none, one of 23 colours, or the colour of the
  picture, title or video behind, at a strength you set. It goes through the glass with any dock (asked for in #55).
  *Same colours everywhere* decides whether the menus, the island, the buttons, the dots and the search bar take it
  too, or only the dock and its icons; the large clock and the top bar can take it as well. It replaces *Glass colour*
  and the floating icons' own colours: what you had is carried over.
- **Selected icon**, one choice for every dock: as the theme, deepens, an outline (white or in the icon's colour), or
  with *Colour on focus* a white, dark or black plate. *Icons at rest*: white, black, or in the look's colour.
- **Theme codes:** your look as a short code of letters and digits in groups of five (Settings → Look & menu → *Share
  this look*): read it off the TV, scan it, or copy it from *Manage from phone*; *Use a theme code* takes someone
  else's. Only how Glassio looks: never accounts, keys or your apps.
- **Clocks:** *Clock style* is one row for the screensaver and one for the background: the large clock, a new
  **analog clock** (hands and marks with nothing behind them, in the middle or at a side; on the screensaver it moves
  with each video), Apple's or Netflix's small clock, or none. *Tall digits* gives every look of the large clock the
  tall narrow digits; its digits sit right under the date; it keeps clear of the music island.
- **Sleep timer:** the TV goes to sleep after 15 minutes to 2 hours, whatever is on screen, with a note a minute
  before. From the menu (Menu items → *Sleep timer*), a remote button, or Settings → System.
- **More in the menu**, each change seen at once behind it (#55). Themes: colour and its strength, floating icons and
  their shape, dock from edge to edge, sizes, corners, glass blur and refraction, glow, the carousel's buttons and
  shade, the island's look, bold text. Background: where the photos come from and their subject, the videos'
  collections, search words and *Lock & release*, the clock's look, size and place, the info's lines. Screensaver:
  its clock, date, weather, place name, fade, lyrics, cameras, and *Preview now*.
- **Pixabay:** its free videos among the screensaver's and the background's collections, and its photos as a Photos
  source, with your own free key (pixabay.com/api/docs). More subjects and search words (ocean, night sky, cars,
  gaming, neon …).
- **The island** opens in one even movement (it sprang past its size and back); open, it shows the time, the date and
  the weather, and a long song name scrolls there too.
- **Remote buttons:** every job has its picture.
- **Dates in your language:** the day and the month on the wallpaper, in the menu, on the screensaver and in the
  island were English in every language (#58).
- **Search:** the earlier searches show only while the selection is on the search bar.
- Fixed (#60, #61): a YouTube video that YouTube doesn't hand out to other apps (videos made for children) left the
  wallpaper black while the dock's glass showed its picture. Its picture is the wallpaper now, with a note saying why.
- Fixed: with a background video that isn't the screen's shape (a tall one, 4:3), the dock's glass and the clock
  showed another part of the video than the page behind them.
- Fixed: Pexels' key no longer travels to other TVs with *Sync between TVs* unless keys are chosen there.
- Fixed: a setting saved as the wrong kind of value can no longer close Glassio.
- After the update: with a glass colour in use the carousel's and the player's buttons take it too (*Same colours
  everywhere* turns that off, together with the menus), and the large clock's digits are tall (*Tall digits* turns
  that off).

## 4.8.1 — back in the dock after an uninstall, new starting choices

- **After uninstalling an app from the dock** (its menu → *App info* → Uninstall) the selection came back on the Play
  button and Down never reached the dock again: the dock still pointed at the icon that was gone. The selection now
  comes back on the icon that took its place, and Down from the carousel goes there too.
- **The screensaver starts as Videos, with every collection on** (Apple tvOS, Amazon Fire TV, Jetson Creative, Robin
  Fourcade); it started as the trailers, with Amazon's collection alone. Only where the type or the collections were
  never chosen: a choice you made stays. Settings → Background & screensaver.
- **Music mode starts off:** a playing song no longer turns the home screen into the player by itself; the player is on
  the Music icon, and the island shows the song. Only where it was never switched: Settings → Music & app rows →
  *Music mode* turns it back on.

## 4.8.0 — profile PINs, lyrics, a smarter music player

- **A PIN for a profile:** a profile can ask for its four-digit PIN when the TV starts, when it wakes after a while and
  when you change to it. A profile with a PIN in Nuvio uses that one, checked by Nuvio; any other profile can get a PIN
  made in Glassio, kept on that TV only (never in a backup, a sync or a report). *Ask for the PIN → Automatic* lets a
  TV go in without it. Settings → Accounts & profiles → *PIN*.
- **Lyrics** (the GitHub version): a song's words beside the player, in time with the song: the line being sung is
  bright and lights word by word, the others are dim and out of focus. Over the video screensaver too. Found by the
  song's name and artist at LRCLIB, NetEase Cloud Music, KuGou and lyrics.ovh (each one a switch); **off until you turn
  it on**, with the lyrics button of the player or of the open island, or Settings → Music & app rows → *Lyrics*.
- **The shuffle button** shows the shuffle set in the music app itself (it never did), and has a second press: the
  song playing starts again each time it ends; a third press turns both off. An app with no repeat of its own is sent
  back to the song's start a second before its end. *Shuffle button repeats a song* turns that off.
- **OK on a music app's card** ("plays where it left off") plays in that app: it could start another app, or nothing.
- **Photos:** new sources *Windows Spotlight*, *Paintings* (the Cleveland Museum of Art's public-domain paintings) and
  *Pexels* (with your own free key). The subreddit source is gone; a TV that used it shows Bing's pictures.
- **Apps folder:** three whole rows that grow as you go down, like the dock (an icon was cut in half with many apps);
  it opens and closes about twice as fast, and a video background waits under it instead of loading again.
- **Smoother over a video background:** the TV no longer holds Glassio at 30 frames a second while a video plays
  behind it; the large clock is no longer painted again at every return to the home screen.
- **Changing profile** starts Glassio once (it started twice, and the selection jumped).
- **Walking along the dock:** the page of an icon you only pass no longer flashes up; it comes when you stop.
- **Clearer writing on pictures:** the island's song, the headings over an app's rows, the Continue Watching cards and
  the search page are bold with one soft shadow, so they read over any background.
- **From 4.7.3-beta1:** HEVC videos are left out by themselves on a TV that can't play them (a green or black
  screensaver), Home Assistant cameras fall back to their live picture, PTZ for Reolink cameras through Home Assistant
  (#40).
- **Fixes:** Left from the player's first button stays in the row (it went to the dock); the dimming after the Apps
  folder goes with the folder; the music player's progress bar is as wide as its buttons; without the Home button
  service the screensaver could start while the What's new tour was being read, a PIN typed or a profile chosen (those
  keys now count as use); a long page of the tour no longer comes down over the dock.

## 4.7.3-beta1 — HEVC, Home Assistant cameras, Reolink PTZ

- **A green or black screensaver on some TVs (#40):** Amazon's aerial videos are HEVC only, and some TVs' HEVC decoder
  fails on them. After the first HEVC video that fails to play on a TV, Glassio plays only H.264 videos there (the
  background and the screensaver; Amazon's collection is left out), by itself. **Settings → Background & screensaver →
  HEVC videos** turns them back on. Problem reports say whether it happened.
- **Home Assistant cameras that said "Can't reach the camera" at random (#40):** a camera whose stream fails, or isn't
  playing after 15 seconds, asks Home Assistant for it again, then shows the camera's live MJPEG picture or its
  snapshots, which Home Assistant has for every camera. The corner camera and the menu's camera try a failing link
  twice more before giving up, as multi-view does.
- **PTZ for Reolink cameras from Home Assistant (#40):** hold OK on a camera of the cameras page: the arrows use the
  Reolink integration's *PTZ* buttons (left, right, up, down, stop; zoom when it is turned on in Home Assistant) and
  ◀ ▶ its *PTZ preset* list. ONVIF cameras work as before.

## 4.7.2 — Electric Eel

- **Electric Eel** (a SmartTube fork) works like SmartTube: what it plays is followed as music (the player, the
  island, playing on in the background), its rows are asked to refresh, and the search's YouTube videos can open in it
  (#51).

## 4.7.1 — crash reports, fixes

- **After a crash, Glassio offers its report** at the next start: the whole report to read first, then Send or Cancel,
  once per crash. **Settings → About → Send crash reports by themselves** (off by default) sends it without asking.
- **Problem reports say more:** the TV's memory and storage, what its video decoders can do, its home and screensaver
  apps, whether the Home button service and TV access work; a video that fails is logged with its format and the
  decoder's words; a crash from an earlier version is no longer included (#39).
- **Screensaver:** a video that fails to play is skipped instead of staying on screen (a Fire TV showed a green
  picture, #40).
- **Search:** YouTube videos open in any installed app that opens YouTube links, so SmartTube's forks (Electric Eel)
  show up under *YouTube opens in* (#51).
- *Show Continue Watching* says it is for the carousel and names the Library's own switch (#50).
- Remote buttons the TV keeps for itself: reports show whether one is set and being watched (#52).

## 4.7.0 — Continue Watching cards, a smarter screensaver, fixes

- **Continue Watching cards:** over your own background, the titles in progress as small glass cards right above the
  dock, from the left across the dock's width (the picture behind stays whole). Up from the dock goes to them, OK opens
  the title, ▼ goes back to the app you came from. An app with its own *Continue watching* row (Netflix, Stremio…)
  shows it as cards while it's selected (per app). Off by default: Settings → Background & screensaver, or the menu's
  Background page.
- **One player and the TV's screensaver together:** with Glassio as the TV's screensaver, the home screen starts One
  player just before the TV's own (the background's own video, back at once), and the TV's screensaver stays for other
  apps. *One player* is always listed now; turned on while the type is the TV's app, the type becomes Videos (#40).
- **The TV sleeps on time:** at the TV's sleep time One player ends and a video background stands still, so the TV goes
  on to its screensaver and sleep (a playing video kept it awake before).
- **Home over the TV's screensaver** (in another app) now brings Glassio up; before, Glassio opened under it.
- **Large clock, Still Glass:** tall narrow digits of thick glass right under the date, bending the picture at their
  edges, the date in the picture's own colour, like a phone's lock screen.
- **Music island:** a paused song goes and stays gone until something plays (it came back for 20 s each time the
  screensaver started); new *A paused song goes* (at once, 5 s, 20 s, 1 min, never) (#49).
- **Remote buttons the TV keeps for itself** (the Netflix button of some boxes) can be learnt through TV access: the app
  the TV opens for it is closed and the button does what you set (#48).
- **Fixes:** the side menu scrolls with many items (the last ones were out of reach) and shows whole rows only; the
  screensaver no longer starts while a pop-up or the cameras' page is in use; the menu order list scrolls with the item
  you carry; Glassio's own dock icons no longer offer App info, rows or catalogs; held OK on the posters screensaver
  opens a menu; *Settings background* steps through all its looks; *Manage from phone* opens on its first row; Up into
  the menu's row of choices lands on the one in use; the *White date* switch is gone (it could close Glassio); a crash
  when a second window drew at start (#39).

## 4.6.1 — fixes

- **Nuvio from Google Play** (`com.nuvio.app`) is recognised like the GitHub build: titles open in it and *Open titles
  in → Nuvio (official)* finds it (#47).
- **An app's rows no longer disappear a few seconds after start** when its catalogs were chosen in their place: the
  carousel waits for the catalogs instead of showing the rows first (#44). *Show its rows* (the app's menu in the dock,
  or Settings → Music & app rows → Apps with channels) brings the rows back in that case.
- **Remote buttons:** while a button is learnt, Glassio writes what the TV itself sees from the remote (through TV
  access) to its log, so a problem report sent right after shows what a button that never arrives sends (#45).
- The TV's see-through pages (*Default home app*) no longer show Glassio's settings through them.
- Problem reports include what stands in each app's place and whose rows it shows.

## 4.6.0 — TizenTube's rows, and rows from another app

- **TizenTube shows rows:** TizenTube Cobalt publishes none, so its icon now shows SmartTube's rows (Subscriptions,
  Recommended, History) by itself, and every card opens in TizenTube. SmartTube has to be installed and signed in
  (the rows come from it); Glassio asks it to refresh them now and then. No companion app is needed (#30).
- **Rows from another app:** any app can show another app's rows: hold OK on its icon in the dock → *Rows from…*, or
  Settings → Music & app rows → *Apps with channels*, where such an app is listed with its own switches for each row.
- TizenTube is treated as a video app: after a video its rows come back, not an empty music player.
- **Fixes:** holding ◀ or ▶ along an app's rows no longer drops the selection to the dock; the side menu's music
  player keeps the selection after Themes, Background or Screensaver was opened.

## 4.5.1 — fixes, and more for the remote's buttons

- **Settings keep the selection** when a row above the one you're on comes or goes: changing the screensaver's *Type*
  threw you out of the page (#30). This applies to every page of Settings.
- **Remote buttons:** *Multi-view*, *Corner camera* and *Shuffle the carousel* are in a button's list of jobs, so they
  work on a press, a double press or a hold (#30).
- Problem reports include an app's rows settings and what the home screen shows, to find why rows go away (#30).

## 4.5.0 — a tidier menu, and your background behind the music

- **The menu:** Themes, Background and Screensaver show their choices across one row (each theme as a small sample of
  itself), with the other settings under them. New in the menu: *Glass over the video* (Bent / See-through) in Themes,
  and the video *Quality* in Background and in Screensaver.
- **Page behind the player** (Settings → Music & app rows): the song's artwork, or your own background, so your video or
  picture stays behind the player. By default your background stays when *Glass over the video* is See-through.
- **The large clock:** smooth edges on the digits (their light edge fades inwards like glass), and a shadow under the
  white date so it reads over a bright sky.
- **The music island:** the song's name scrolls smoothly (the letters no longer tremble) with a short shadow under them.
- **Search over a bright picture:** the bar, the earlier searches and the headings stay readable.
- **Fixes:** Down to the Library works with *Bounce at the edges* off (#41); the background video no longer shows
  between the screensaver's trailers; the screensaver closes an open menu, so nothing is left on screen without a
  selection afterwards; a video's still is never kept when it is one flat colour (a green page on a Fire TV, #40).

## 4.4.2 — fixes, and the two versions talk to each other

- **Video background on some boxes (Amlogic):** the still picture of each video is now copied from the video on screen,
  so Glassio never opens a second decoder for the same video (on a UGOOS AM9 Pro the switch to an HEVC video with two
  decoders open ended in a reboot). Video thumbnails are made one at a time.
- **Cameras:** the cameras page and multi-view show up to nine cameras (a grid past four), and they work without the
  Home button service too (Fire TV): Glassio shows them in its own screen.
- **Backups between the GitHub and the Google Play versions:** *Restore backup* in one takes the other's settings
  directly when both are on the TV (each checks the other is really Glassio).
- **Weather:** with no city typed it follows the TV's time zone (it used Baghdad for everyone).
- **Fixes:** the TV's screensaver setting no longer crashes Glassio when the TV closes it; an empty Library can be left
  with Up; the TV's *Allow USB debugging?* window no longer comes back every few minutes after it was dismissed (and the
  Google Play version only asks from TV access); Fire TV notes which settings screens it has, for a problem report.

## 4.4.1 — fixes

- **Screensaver and background videos** load as far ahead as before 4.4.0 again on every TV: on weaker TVs (and in
  Lite) the smaller buffer made the video stop to load.
- The old *My video* background is moved to *Videos · My videos* as intended (since 4.3.0 the move never ran).
- A photo source that keeps refusing is asked less and less often (it was every 30 seconds), and so are the doorbell's
  and Nuvio's ports when another app holds them.
- Google Play no longer requires Wi-Fi for Glassio: TVs on a cable only can install it.
- Problem reports include the screensaver's quality and the photo source.

## 4.4.0 — Cameras, and a lighter Glassio

As always, each new thing is a choice: with your settings left as they are, Glassio behaves as before except where
noted.

- **Cameras**:
  - Multi-view never goes past the screen: one row when the cameras fit, else two by two, as big as the screen allows
    (*Layout*: Automatic, One row, Two by two).
  - **The cameras page**: your multi-view cameras over the whole screen until Back. The arrows choose one, OK turns
    its sound on. From the menu (Camera → *Whole screen*), a remote button or Settings. Optional: the menu's Camera
    opens it directly, and the selected camera's sound plays by itself.
  - **PTZ**: hold OK on a camera of the cameras page to move it with the arrows, then zoom and presets (ONVIF
    cameras, or Home Assistant's `onvif.ptz`).
  - Multi-view keeps the remote's arrows and OK (they moved the app behind it); OK opens the cameras page.
  - Every camera plays: the screensaver's, the background's and a trailer's video wait under the cameras and give
    their decoder back, then go on where they were with a sharp picture in between. A camera beyond the TV's hardware
    decoders plays on the processor, and one that can't start is tried again.
  - Smoother over the screensaver, and one ▼ opens and closes them again.
- **Lite** (Settings → System → Performance → Mode): the same look, lighter on memory and the processor.
- **Lighter for everyone**: away in another app for a few minutes, Glassio lets its pictures go and brings them back
  when you return.
- **Unneeded apps** (Settings → System): turn off the TV's apps that only send reports, show ads or install other apps.
  Nothing is removed, and each one can be turned back on.
- **Supporters** in Settings → About. Thank you!
- Fixes: removing a camera, a hidden video or one of My videos keeps the selection on the page (and asks first); in
  the screensaver, ◀ ▶ skip hidden videos and the home screen keeps its selection after the hold-OK menu; a title
  removed in the Library leaves the selection on the next one.
- More settings on the phone page (the cameras' layout and page, the Performance mode).

## 4.3.0 — Manage from phone, always at hand

As always, each new thing is a choice: with your settings left as they are, Glassio behaves as before except where
noted.

- **Manage from phone**:
  - Its QR code is in the menu (*Manage from phone*, with *Keep the page on*) and in Settings' search while nothing
    is typed.
  - *Keep the page on* → **Always** (now the default): the page runs whenever Glassio runs, with one code for this
    TV that no longer changes with the timer. *New code* (Settings → System → Manage from phone) makes another one.
  - Save the page to your phone's home screen as an app. The TV also answers to a name on your network
    (`glassio-<your TV>.local`), so the saved page keeps working when the router gives the TV another address: open
    the page's System → *Address by name*, then add it to the home screen.
  - More settings from the phone: theme, glass colour, language, the clock at the top, autoplay, the screensaver's
    type, start and *One player*, the large clock and more.
  - Glassio's lights reach the top of the phone's screen (it showed a black band), and the TV's Manage from phone
    page scrolls (its last row was cut off).
- **Nuvio's and Stremio's apps** (and their forks) show their own rows when they publish any, like every app with
  rows.
- **Settings button**: with Nuvio connected it becomes your Nuvio profile's picture by itself, as long as you never
  chose a look for it (*Nuvio's picture by itself*, on).
- Settings → New no longer counts rows it can't show.

## 4.2.1 — fixes

Fixes for what was reported after 4.2.0. Nothing new to set up.

- **My videos**: YouTube videos show their own picture in the lists and as the background's still picture; the
  picture list no longer jumps back to its first row while its pictures load; *Play only one of them* now also
  counts for the background on *My videos*.
- **TV access (ADB)**: Glassio no longer opens over the TV's *Allow USB debugging?* window when the TV starts (hidden
  behind Glassio, it stayed unanswered and the TV asked no app again until a restart). One window at a time, Glassio
  opens once it is answered, and *Cancel* stops the asking until you open the TV access page. A TV already stuck
  needs one restart after the update.
- **Fire TV**: Android settings (and Wi-Fi, Bluetooth, the setup's settings pages) open Fire TV's Settings instead
  of coming back to Glassio.
- **Android 11 TVs**: the Home button service missed other apps' windows on some TVs.
- Settings: a page that starts with notes (TV access) selects its first row.

## 4.2.0 — Jellyfin, One player, remote buttons that do three things

Everything from 4.1.1-beta1, and what its testers asked for after it. As always, each new thing is a choice: with your
settings left as they are, Glassio behaves as before except where noted.

- **Jellyfin**: connect your server with a code (Quick Connect) or a password (Settings → Accounts & profiles).
  - Its film and series libraries become catalogs in the carousel; what you are watching joins Continue Watching;
    your favourites get a row in the Library; its titles come first in the search.
  - Play opens the title on its page in the Jellyfin app, and Back brings you to Glassio.
  - Each part has its own switch (*What Jellyfin brings*).
- **The screensaver on the home screen** (*One player*, on): no screen of its own. With the screensaver's videos
  as your background it simply goes on with the same video, so coming back is instant; ◀ ▶ step through the videos.
  - **Videos** is now one background choice with *Plays*: all the videos, your own videos, or one video on a loop.
  - **YouTube** videos and **playlists** among *My videos* (up to 200 videos a playlist), each link on or off.
  - **Pexels** videos for the words you choose, with your own free key.
  - **Hold OK on a video** to keep it or never see it again (*Hidden videos* brings them back).
  - In the menu: Screensaver → *Collections*, *YouTube lists* and *One player*; Background → *Large clock*.
- **Remote buttons**: each button can have its own job for a press, a double press and a hold.
  - New jobs: *Close the app in front* (through the TV's ADB) and **TV inputs**, a small window of your inputs over
    any app (a button set to the Inputs icon said "not installed").
  - **Hue lights off / on** from a button now come back exactly as they were (they came back dimmer).
- **Glass over a video background** (*Glass over the video*): *See-through* lets the video itself show through the
  dock, the island and the menus, sharp and live, instead of a bent copy.
- **Weaker TVs**:
  - *Recommended for this TV* (Settings → System → Performance) shows what the TV is and sets what suits it in one
    press.
  - Changing one performance setting no longer turns the whole mode into Custom: only that setting is yours.
  - Slides can change on their own *only on the carousel* (Settings → Carousel → *Where*), and the lightest mode
    does this by itself.
  - Lighter in many places: pictures, the island, the rows, the search (no *Popular this week* under 3 GB until
    you turn it on).
- **Rows above the dock** (Settings → Music & app rows): an app's row sits right above the dock, and the large clock
  stays in view above it.
- **Cameras**: a camera that answers in an unusual way no longer closes Glassio; Home Assistant cameras that can't
  stream show their live picture or snapshots instead of loading for ever.
- **Manage from phone**: Jellyfin sign-in, the Pexels key and YouTube links.
- **What's new**: the tour now covers everything since 4.0, on its own light look.
- **Fixes**:
  - the Jellyfin app froze while Glassio showed its rows;
  - cards and the carousel stayed grey when the TV woke before its network (they load again when the network is
    back);
  - the Search icon in the dock's second row did nothing;
  - Settings: Right from a section lands on its first row, About opens with one press;
  - pop-up lists over the search read the posters behind them;
  - back from the screensaver over a video: one fade, no blurred picture first;
  - the background and the screensaver stay on the same place of the same video.

## 4.1.1-beta1 — what 4.1.0's testers asked for (beta)

A beta: new features first, a little less tested. Get it with Settings → About → Updates → *Beta*. Everything new is
a choice: with the settings left as they are, Glassio behaves as 4.1.0 except where noted.

- **Search icon**: OK on it right after moving onto it opened nothing (the page wasn't up yet); now it goes
  straight into typing.
- **Rows above the dock** (Settings → Music & app rows, off): an app's single row sits right above the dock, so the
  large clock and the top of the page stay in view.
- **Screensaver and background share their video** (*Same video as the screensaver*, shown with the screensaver's
  videos as background, on): the screensaver starts with the background's video where it was, and the background
  goes on with the one the screensaver ended on: one video to load instead of two.
- **Lighter while away** (*Let the video go while away*, on): in another app or the screensaver, the background
  video is let go after a few seconds and taken again on the way back.
- **Hide a screensaver video** (*Hold OK asks*, off): holding OK on a video opens a small menu: keep it (the lock,
  as before) or never show it again. *Hidden videos* brings any of them back.
- **Pexels** in the screensaver's *Collections*: free videos from pexels.com for the words you choose, with your
  own free Pexels key.
- **A YouTube link** can be one of *My videos* (screensaver and the screensaver-videos background).

## 4.1.0 — Search, nine languages

First out as 4.1.0-beta1 on the Beta channel; this is it for everyone, with what the beta's testers asked for.

- **Search**, on from the start (Settings → Continue Watching & Library → *Search* turns it off): a Search icon in
  the dock, second after your first app, whose page comes up in the carousel's place. Also a *Search* row in the
  menu and a remote button.
  - *Films and series* as cards with the name, year and rating inside (wide cards or posters, sized to fit above
    the dock), your progress on titles you are watching, and *Popular this week* before anything is typed.
  - OK on a title lists where it can be watched now: your streaming apps that have it, the Nuvio apps, Stremio,
    or *Save to the Library*. Or straight into one app you choose.
  - *YouTube* videos open in SmartTube or YouTube; *Music*: SoundCloud's songs play while you stay in the search,
    and a Spotify card opens Spotify's own search.
  - Choose which row comes first (films, YouTube or music); more results are added as you reach a row's end.
  - Stremio can play a film at once with the source your rules pick (quality, size, HDR, no cinema recordings).
  - Every part has its own switch, and *Stay in the search* keeps ▼ and ▲ inside it.
- **Nine languages**: every screen in Arabic, Persian, Turkish, French, Spanish, German, Russian and Portuguese,
  changed at once (Settings → System → *Language*). The translations were made by machine: tell us where the
  wording is wrong.
- **Nuvio One** and **Nuvio+IPTV** are among the apps a title opens in.
- **Smoother**: Glassio has itself compiled once after each update (Android ran it uncompiled for days); walking
  along the dock no longer brings up the pages of the icons you only pass over.
- **Remote buttons**: a button that sends no key code (some remotes' Netflix and app buttons) can be given a job.
- **Settings**: *Remote buttons* and *Manage from phone* first in System, *Search* first in its section; pop-up
  windows over Settings are lighter.
- **Fixes**: no crash when a TV runs low on memory (a picture is made smaller instead); the TV's own ADB isn't asked
  again every minute when it doesn't answer; back from the screensaver the carousel is no longer black for a
  moment; the search opened from the menu over an app's rows; Left inside a settings page goes up one page.

## 4.1.0-beta1 — Search, nine languages (beta)

A beta: new features first, a little less tested. Get it with Settings → About → Updates → *Beta*.

- **Search** (off by default; Settings → Continue Watching & Library → *Search*): a Search icon in the dock whose
  page comes up in the carousel's place, like Music and Inputs. Also a *Search* row in the menu and a remote button.
  - *Films and series* as cards with the name, year and rating inside (wide cards or posters, two sizes), your
    progress on titles you are watching, and *Popular this week* before anything is typed.
  - OK on a title lists where it can be watched: the streaming apps that have it now, the Nuvio apps, Stremio, or
    *Save to the Library*. Or straight into one app you choose.
  - *YouTube* videos open in SmartTube or YouTube. *Music*: SoundCloud's songs start and Glassio comes back to
    the search while the song plays; a Spotify card opens Spotify's own search with your words.
  - Stremio can play a film at once: Glassio asks your add-ons, sorts the sources by your rules (quality, size,
    HDR, no cinema recordings) and hands the one you pick, or the first, to Stremio. Glassio itself plays nothing.
  - Every part has its own switch: each group, each app, the keyboard's history, the page behind it, *Stay in the
    search*.
- **Nine languages**: every screen of Glassio in Arabic, Persian, Turkish, French, Spanish, German, Russian and
  Portuguese, changed at once (Settings → System → *Language*). The translations were made by machine: tell us where
  the wording is wrong. Arabic is now formal Arabic.
- **Nuvio One** is one of the apps a title can open in.
- **Smoother after an update**: Android ran a newly installed Glassio uncompiled for days (slow page changes);
  Glassio now has itself compiled once after each update, a minute after it starts.
- **Remote buttons**: a button that sends no key code (some remotes' Netflix and other app buttons) can now be
  given a job (Settings → System → *Remote buttons*).
- **Fixes**: back from the screensaver the carousel is no longer black for a moment; pop-up windows over Settings
  are lighter; Left inside a settings page goes up one page.

## 4.0.0 — profiles, your streaming apps, new Settings

First out as 4.0.0-beta1 on the Beta channel; this is the same version for everyone.

- **Profiles**: one Glassio per profile of your Nuvio account, each with its own look, dock, catalogs, Library and
  Continue Watching (the TV's own settings stay shared). *Who is watching?* at start or from the menu, Nuvio's
  profile pictures, a greeting at the top of the menu (Settings → Accounts & profiles). Your current setup becomes
  your profile as it is: nothing is lost.
- **Your streaming apps**:
  - *Catalogs for apps*: with Netflix, Apple TV, Prime Video … selected in the dock, the carousel shows that app's
    catalogs, with your titles in progress on that service first (off by default; Settings → Catalogs & add-ons, or
    hold OK on the app → *Catalogs*).
  - *Play opens the streaming app*: Play opens the title's own page in Netflix, Apple TV, Prime Video or Disney+
    when one of them has it; choose which apps (off by default).
  - *Platform rows* in the Library ("On Netflix", "On Apple TV" …) and a *Country* for what is offered where.
- **New Settings**: 11 sections instead of 19, in groups, every setting in one place (with links where it is
  needed elsewhere), long lists on their own pages. *New* gathers the settings this version added, *Changed* lists
  every setting you changed with *Back to default*, and the search finds any setting, also inside those pages.
- **Library**: scrolling is one smooth movement like the Apple TV app's, also with a button held down.
- **Screensaver trailers**: the first trailer no longer starts over, and with nothing to play (no titles, no
  trailer found, no internet) the posters show until a trailer is found again.
- **Report a problem** (Settings → About): a few words typed on the TV, sent with what helps fix it (version, TV,
  a few settings, the last log lines), cleaned of anything private and shown in full before it goes.
- **New looks to choose**: carousel buttons that follow the theme, *Carousel shade* off, the Music & Inputs page
  as Glassio's lights or the carousel's picture blurred, glass pop-ups over Settings.
- **New defaults** for a new install: the edge-to-edge dock with 7 apps, the island, trailers as the screensaver
  and more. Settings you already chose stay as they are.
- **Fixes**: the selected icon's glass on the way back from the Library, the glass colour going off during slides,
  the edge-to-edge dock keeping the selected app in the middle when apps are hidden or added (its glass now bends
  at the rims), the left shade switch working at once, the selection no longer jumping to the section list in
  Settings, New and Changed opening without a stutter, sharper clear glass and a lighter dock while sliding.
- **Under the hood**: Android 17 ready (targetSdk 37), the latest libraries and build tools, background work on one
  scope, the Hue bridge's certificate pinned.

## 3.8.0 — a big update, out with GTA VI

- **Dock**: *Apps in a row* (how many fit), *Dock from edge to edge* as a strip that loops with the selected app in the
  middle, *Dock glass* on or off, and with the dock in the middle the home screen stays on your background
  (Settings → Dock & icons).
- **Inputs icon**: your HDMI inputs above it, like the Music icon's apps: change an input's icon (hold OK), choose
  which inputs show and their order.
- **Icon packs** install straight from Glassio (GitHub / F-Droid), with quicker Suggested icons.
- **Hide a title**: hold OK on Play → *Hide this title*. Settings → Carousel → *Hidden titles* brings it back.
- **Continue Watching** can open a title in the app it was watched in (*Open where it was watched*).
- **Music**: long song names scroll in the island a few times, then rest; over your own picture or video the song's
  artwork shows only on its player, and the glass fades to it with the player.
- **Multi-view cameras**: sharper, smoother to open and close; a screensaver trailer pauses under them.
- **Updates: Stable or Beta** (Settings → About → Updates). Beta gets new features first.
- **Support Glassio** with a PlayStation gift card (PSN, USA), typed and sent from the TV (Settings → About).
- **Faster and lighter**: nothing redraws while the home screen is still; lighter video, aerial and photo backgrounds;
  smoother slides and Library rows; the first screensaver trailer shows in about 2 seconds.
- **Glass and glow**: no seams with a light blur, an even glow on every side of the icons (no thin white line), the
  large clock blurred once over still pictures.
- Also: a left shade switch, subreddit photos, a confirmation before disconnecting Bluetooth, Settings no longer
  reopens on About, and a new What's new tour.

## 3.7.3 — safety and steadiness

- **Bluetooth in the menu** now lists devices on Android 8 to 10 too.
- **Doorbell pop-up**: an optional token (Settings → Cameras), so only Home Assistant can show it. Off by default:
  nothing changes until you turn it on.
- **Nuvio control from Home Assistant** refuses any request without its token.
- **Downloads from a link** (phone page): up to 1.5 GB for a video, 40 MB for a picture, and they stop before the TV
  runs out of space. The phone page also stays responsive while a big file uploads.
- **Backups with or without sign-ins** (Settings → System → *Sign-ins in backups*): off, the accounts and keys stay on
  each TV, and restoring such a backup keeps this TV's own.
- **Sync**: the pairing code and the sync key come from a secure random source (paired TVs stay paired).

## 3.7.2 — Bluetooth in the menu, smoother music, rows brightness

- **Bluetooth in the menu** (Settings → Menu & themes → In the menu): your paired devices with their state and battery;
  OK connects or disconnects one (needs TV access, ADB), and *Pair a new device* opens the TV's own pairing page.
- **Music**: a new song comes with its own artwork (SoundCloud and other apps that send a link: no stand-in picture
  first); Play on an app's idle player keeps the selection on the player; the Music icon keeps SmartTube's player
  between two videos.
- **Smoother changes** between a music player and an app's rows: no lighter or darker moment, and an app's rows open on
  their own blurred card at once.
- **Channels**: *Brightness* of the blurred card behind the rows, and *Nothing playing: the app's player* — the idle
  player (an app's icon and Play) for every music app, or only some.

## 3.7.1 — SmartTube and TizenTube as music, smoother page changes, the music player in every music app

- **SmartTube and TizenTube** are followed as music while they play: their player in the dock (also in the background,
  with the video's title, channel and picture), among the Music icon's apps, and their rows when they play nothing.
- **Music apps**: an app's own song shows its player, also when you chose its rows; its rows come back once it stops.
  With its rows hidden, its player (or its icon and Play when nothing plays). The island never shows over the player,
  and after Stop another app's paused song doesn't come up in its place. The page takes the artwork of the song shown.
- **The Music icon**: the player on the song's page while a song is on; the music apps on their grey page once it stops.
- **Page changes**: from the carousel to an app's rows, the music apps or a player (and back) the carousel no longer
  flashes, in the page or in the glass of the dock and icons; rows keep their blurred-card background and start from
  their own card's blur; back on the carousel the title comes with its picture.
- **Channels**: Continue watching shows what was watched last first, read again each time you come back to Glassio.
- **Trailers**: one below 480p is passed over for the next; with none sharp enough the picture stays.

## 3.7.0 — your picture as the settings button, Menu & themes in groups, hide an app's rows

- **The settings button** (Settings → Menu & themes): *Hello*, the handwriting *hello* in its pill again, *Menu*, or
  **your own picture** in a circle — scan the QR code on the TV and press *Upload a picture* on your phone (or use a link).
  Next to a picture the clock is a little larger.
- **Menu & themes in groups**: *Top bar* (the settings button, clock, date and weather, auto-hide — moved here from
  Background & glass and Dock & icons), *Look*, *Menu* (with what shows in it) and *TV inputs*; rows under a switch that
  is off are hidden.
- **Hide an app's rows**: hold OK on an app with channels → *Hide its rows* / *Show its rows*.
- **Sync**: *Performance* is its own part, off unless you turn it on, so a weaker TV keeps its own settings; turned off,
  the TV goes back to its own performance mode.
- **The What's new tour** is short: what's new, then everything Glassio does in three pages; on its last page (the GitHub QR code) only OK closes it.

## 3.6.0 — Sync between your TVs, your Nuvio profile, the settings button
- **Sync** (Settings → Sync): one TV is the main one, the others follow it over your home network, live (a change on
  the main TV shows on them a moment later) or only when you press Sync now. Found on their own, paired once with a
  4-digit code shown on the main TV. Each TV chooses what it takes: look and theme, dock and icons, home screen,
  channels and music, screensaver, add-ons and catalogs, library and likes. Off unless you turn them on: keys (TMDB,
  Unsplash, Home Assistant), the Hue bridge, cameras and doorbell, remote buttons, the app lock. Never synced:
  sign-ins (Nuvio, Stremio, Trakt, Simkl), performance and HDMI inputs. Pause sharing on the main TV to try things
  out; one way only, from the main TV to the others.
- **Nuvio profile** (Settings → Connections): Continue Watching, the Library and the account's add-ons can follow
  another of your account's profiles (#16).
- **The settings button** (Settings → Menu & themes): sliders, a gear, dots, lines, a person or "hello", in a rounded
  square, a circle or no frame, with a soft shadow over bright pictures.
- **Backups** say what moves to another TV and what stays, and ask before a restore replaces everything.

## 3.5.0 — Channels: an app's rows in the carousel's place, music apps and the Music icon
- **Channels** (Settings → Channels): select an app in the dock (YouTube, Shahid, Prime Video, Netflix…) and its rows
  (Continue watching, Recommended…) take the carousel's place. ▲ goes into them, ▲ / ▼ moves between rows (one or two
  at a time, an app's other rows come in one by one), OK opens the card in its app, Back returns to the app.
  Layout, cards in a row, the Library's grey page or the selected card's picture blurred, the Library's zoom and glow,
  the app's name in its icon's colour, Hue lights following the card, and each app's rows hidden or reordered.
- **Music apps in the dock** show their player, also with nothing playing (Play carries on where the app left off,
  without opening it). Settings → Music / Channels: any music app can show its rows instead.
- **The Music icon** shows your music apps (drawn like the dock's tiles), or the player while a song plays: OK plays,
  hold OK opens the app. Pause, Stop and ▼ come back to the Music icon.
- **The player follows the app that starts playing** (SoundCloud after Spotify), and the island shows the song over the rows.
- **Nuvio and Stremio** always keep the carousel (the island shows what plays).
- **Catalogs with Torrentio**: an add-on link with "|" in it (Torrentio's settings) stopped every catalog from
  refreshing ("Illegal character in path", #15).

## 3.4.0 — trailer volume, clearer clock glass, more music apps, Hue and Glassio on remote buttons
- **Trailer volume** on the home screen (Settings → Carousel, and the menu's Trailer page) and in the Trailers
  screensaver (its settings and the hold-OK menu). The TV's own volume stays as it is.
- **Large clock glass**: how much the glass digits show, down to clear glass with just its rim (home screen and screensaver).
- **Music**: iHeart, SoundCloud, TuneIn, SiriusXM, Qobuz, Amazon Music and more; any app that says it is an audio app
  is followed and controlled by the player. Artwork from apps that only send a link to it (SoundCloud showed a grey
  square), and Glassio's own artwork for a song that has none.
- **Remote mapping**: a button can open **Glassio itself** (for a remote whose Home button doesn't work, #13), or turn
  a **Hue** room, zone or every light off (pressed again: on).
- **Hue sync**: every light gets its new colour at the same moment (a Bloom no longer lags behind the Play bars).
- **Smoother**: the dock opening (lighter veil), the carousel's slide settling, and Up held through the Library goes
  through Continue Watching to the dock without the row jumping sideways.
- **Fire TV**: "Allow Glassio" (TV access over ADB) works when the TV never asked at 127.0.0.1 (#14).

## 3.3.1 — HDMI inputs on plain-Android TVs, screensaver fixes
- **HDMI inputs** open on TVs running plain Android with their own UI (no Live TV app, e.g. Chinese boards with
  Wisdom UI): Glassio shows the input itself, full screen; Back comes home. Settings → Menu & themes → *Inputs open in*:
  Automatic, the TV's app or Glassio.
- **Trailers screensaver**: the title's picture shows while the first trailer loads (no black screen); without the
  internet it says so instead of "No trailers found", the note keeps moving (no burn-in on OLED), and the trailers come
  back by themselves when the connection does.
- Cleaner code: unused settings and icons removed, compiler warnings fixed.

## 3.3.0 — Trailers screensaver, glass colour, bold text and many fixes
- **Trailers screensaver** (Settings → Screensaver → *Type*, also in the menu's Screensaver page): the carousel's
  trailers one after another, with the title's logo and details like the carousel and subtitles above them. **OK**
  opens the title in Nuvio, **hold OK** opens a menu (Open in Nuvio, Next trailer, Library, Like, Sound), **◀ ▶** skip.
  Sound, Cinematic / Original size, logo, details, synopsis, subtitle size and how long the details show are all
  settings. The clock moves out of the logo's corner.
- **Posters screensaver**: OK opens the title on screen in Nuvio, ◀ ▶ go to the next or the one before.
- **Glass colour** (Settings → Menu & themes, and the menu's Themes): a tint through all the glass — dock, icons, menus,
  panels — **black** or **petrol**, still see-through like a tinted window, with its own strength. It stays the same
  while slides change.
- **Bold text** for all of Glassio's writing (Settings → Menu & themes).
- **Trailers**: when Cinemeta lists none, Glassio finds one on **TMDB**, then with a **YouTube search**; always the best
  quality the source has (up to the screen's own, 4K on a 4K TV); subtitles **one line at a time** (no more rolling up)
  with their own **size**; the window always stays on screen and shows with the first frame; they start sooner.
- **Settings remembers where you were**: it opens on the page and row you left.
- **Nothing selected, never**: after the Apps folder and Home, or an app opened from the folder, the selection always
  comes back.
- **Music mode**: the music page stays when you go down into the dock, and it no longer opens by itself when Glassio
  starts with a song left paused.
- **Carousel**: it plays on by itself while it is selected (a paused song stopped it), its work between slides is
  spread out (lower, steadier CPU), and the screensaver no longer stays running hidden behind it.
- **Library**: holding a button moves faster.
- **Settings**: more room between groups; the dock's look (blur, refraction, brightness, glow, icon zoom, corner
  radius, auto-hide) moved to **Dock & icons**; the screensaver's info is under *On screen*.
- The What's new tour shows everything new and always ends with a QR code to Glassio on GitHub.
- New defaults for new installs (trailers in full quality and a window, Music mode, the dock at the bottom…).

| | |
|---|---|
| ![Petrol glass](docs/screenshots/70-home-petrol-glass.jpg) | ![Dock, petrol glass](docs/screenshots/71-dock-petrol-glass.jpg) |
| ![Trailers screensaver](docs/screenshots/72-screensaver-trailers.jpg) | ![Trailer screensaver menu](docs/screenshots/73-screensaver-trailer-menu.jpg) |
| ![Glass colour and bold text](docs/screenshots/74-settings-glass-colour-bold.jpg) | ![Dock look](docs/screenshots/75-settings-dock-look.jpg) |
| ![Screensaver: Trailers](docs/screenshots/76-settings-screensaver-trailers.jpg) | ![What's new in 3.3](docs/screenshots/77-tour-whats-new-3-3.jpg) |
| ![Glassio on GitHub](docs/screenshots/78-tour-github.jpg) | ![Carousel](docs/screenshots/81-carousel.jpg) |
| ![Carousel settings](docs/screenshots/79-settings-carousel.jpg) | ![Background & glass](docs/screenshots/80-settings-background-glass.jpg) |

## 3.2.2 — Trailer fixes
- Trailers no longer stop by themselves after a few seconds, and their sound no longer plays twice: a remote
  button or Hold Home could open a second Glassio beside the home one, and both played the trailer.

## 3.2.1 — Every icon in a pack, icon search, Recent apps without USB debugging
- Icon packs now show **every icon** they include, also the ones not linked to an app — Projectivy / Blueprint style
  packs showed only part of theirs.
- **Search icons** in the icon picker (hold OK on an app → Change icon): type part of a name and every installed
  pack is searched at once.
- **Recent apps without USB debugging**: Glassio lists the apps you used lately from what its Home button service
  sees, so ADB no longer has to stay on. With USB debugging on the list is exact as before (switch: Settings →
  Remote mapping → *Recent apps use TV access*). Optional *Usage access* adds apps opened before Glassio started.

## 3.2.0 — Remote mapping
- **Remote mapping** (Settings → **Remote mapping**, #12): give any remote button an app, the **Apps folder**, the
  **recent apps** or a **TV input**; it works in any app (with the Home button service). Pressed again, the Apps folder
  and the recent apps close. Shuffle, multi-view, the corner camera, Hold Home and Back for the screensaver live here too.
- A locked app's menu (hold OK) asks for the code first; signing out of any account asks first.
- The row you change with ◀ ▶ takes the **Switch colour** (burgundy, green or purple).
- Fixed: in Music mode, opening the dock showed the carousel title behind it; the selection is always back after the
  screensaver, the Apps folder or the recent apps.

## 3.1.0 — Hue Sync, a new Settings with search, a self-hosted Nuvio
- **Hue Sync** (Settings → **Hue lights**): Philips Hue lights in the colours of what's on screen — the backdrop, the
  poster or the logo, your video background, trailers, the screensaver's videos and the music's artwork.
  - Each light follows its own part of the screen (left, right, top, corners, a gradient strip along the edges…, with
    pictures of each choice), or its place in a Hue **entertainment area**. *Blink it* shows which light is which.
  - Philips lights get colours inside their own range; other makes (Lidl Livarno, Tuya…) get hue and saturation.
  - Optional: the lights take the colour of the **app selected in the dock** or the **poster in the Library**, each with
    its own brightness.
  - Intensity, brightness, follow the picture's brightness, change speed; a new title's colours come at once.
  - When you open an app or a film, or the TV turns off: back as they were, dimmed, off or left.
- **Settings**: grouped like iPhone Settings (rounded cards, thin lines, a white selection), **search** with Glassio's
  own keyboard, quicker to open and to move through, and a **switch colour** (burgundy, green or purple).
- **Manage from phone**: redesigned like iPhone Settings, light and dark, with a search.
- **Nuvio**: a **self-hosted Nuvio backend** (server address, anon key, optional TV sign-in page) and sign-in with
  email (#11).
- **Home Assistant**: Glassio can send Nuvio's playback to Home Assistant and take pause / play / seek from it, without
  Home Assistant polling the TV.
- **Music**: the dock's Music icon opens the music page (even with Music mode off); Pause / Play show at once; names
  cross-fade in place; leaving a YouTube video keeps the music page and the selection.
- **Library**: holding Down glides at a steady pace (also with fast key repeat).
- **Cameras**: multi-view blurs everything behind it, on the home screen and the screensaver. The screensaver never
  starts during a trailer.

## 3.0.0 (and 2.0.8 – 2.0.10) — music, trailers, inputs and a new screensaver
- **What's new tour**: after an update, Glassio shows a short tour of what's new and where to switch each thing off or
  change it (Settings → About → *What's new* opens it again).
- **Music** (Settings → **Music**): Now Playing from any music app (Spotify, YouTube Music, Apple Music, Anghami,
  YouTube…).
  - **Music mode**: the home screen becomes a full-screen player with the blurred artwork, and songs cross-fade.
  - A small player in the menu (press ▶), a Music tile for the dock, and a **dynamic island** on the screensaver and the
    home screen: Up opens it with its controls, Down closes it.
  - Play, skip, **shuffle** (the same in every player) and **stop** from anywhere.
  - The island and the large clock follow your theme: black, white, frosted, clear or still glass.
- **Trailers**: a title's trailer plays in place of its picture, in Glassio's own player (no YouTube buttons, it starts
  in about a second), in **Cinematic** (fills the screen, its black bars cropped), **Original** or a small **Window**.
  - **Subtitles in your language**, translated when YouTube has none.
  - **Starts by itself** after a few seconds on a title, only while the carousel is selected (never from the dock).
  - A **Trailer** page in the menu (play / stop, starts by itself, size, dock, subtitles, sound), and **hold OK on a
    poster in the Library → Trailer**. The dock and the menus' glass follow the trailer.
- **Inputs**: the TV's HDMI inputs and HDMI-CEC devices (PlayStation, receiver…) in the menu and as dock icons.
- **Cameras**: multi-view with up to 4 cameras, Home Assistant cameras, remote buttons for multi-view and the corner
  camera.
- **Screensaver**: a large clock in your theme's glass (Up shows or hides it), hold OK to **lock** a video you like
  (*Locked only* plays just those), Down shows the cameras, and it closes smoothly through black.
- **Continue Watching** exactly as in Nuvio, with **Next Up** (the next episode of series you finished, #10), and
  *Open in* to choose the app for a Library title.
- **Smoother**: frosted glass slides as smoothly as clear glass, a faster start, a smoother carousel.

## 2.0.5 / 2.0.6 — backgrounds, a glass clock, app lock and the doorbell
- **Backgrounds** (Settings → **Background & glass**): title backdrops, **Photos in 4K** (Bing, Wikimedia Commons,
  Unsplash with a free key, or your own), **your own video**, or **the screensaver's videos**. Each has **Next** and
  **Shuffle**, fades like the screensaver and is kept in a cache that clears its oldest files. The place and credit
  can show on the background, like on the screensaver.
- **Large clock** over the background, made of the dock's glass (or white). Size, position and the **Glass blur**
  setting apply to it, and it follows a video background live.
- **Depth effect** for photos: the subject comes in front of the clock (done on the TV with a small depth model,
  only for pictures).
- **App lock**: lock any app with a 4-digit code (0000 by default). Hold OK on it → Lock. A glass code window opens it
  as soon as the code is right, with an optional hint. Only apps opened from Glassio are locked.
- **Doorbell from Home Assistant**: the camera pops up in the corner over any app, with a soft chime and your own words
  (ready-made Arabic or English). See [Doorbell](README.md#doorbell-pop-up).
- **Cameras**: *Find cameras* adds every channel of a recorder (NVR/XVR). You can choose the doorbell camera, make it go
  round your cameras, and set the size of the Hold Home camera.
- **Sharp corners** for the menus, dock and icons. New theme names: **Dynamic Glass**, **Still Glass**, **Frosted Glass**.
- Smoother glass in every theme, in step with the background, and much less memory with your own background.

## 2.0.4
- Coming back from Settings is smooth at once (the home screen and the Library are no longer rebuilt).
- **Sync** also carries removals made in Nuvio, on Trakt or on Simkl to the other accounts, and says what happened
  with each account. Glassio keeps within Simkl's daily request limit.
- Glass menus keep the remote inside them; the shuffle button works with any remote button.

## 2.0.3
- **Hold OK on Play**: a small glass menu to add the title to your Library, **Like** it (sent to Trakt and Simkl) or
  **change its artwork** from small pictures. Apps in the dock get the same glass menu.
- **Sync** (Settings → Connections): Library, likes and Continue Watching kept the same on Nuvio, Trakt and Simkl.
- **Shuffle button**: pick any remote button to shuffle the carousel; titles a catalog has just added come first.
- The corner camera can go round your cameras on its own.
- Logos appear faster, and the title's name shows when a logo is missing. Continue Watching switched off in the
  carousel stays in the Library.

## 2.0.2
- **Settings → Cameras**: everything about your cameras in one place, and you choose which camera opens when you hold
  Home and how long it stays (20 s by default).
- Back from standby, the TV opens Glassio again instead of the Google TV home.
- Screensaver videos and pictures always leave 3 GB free on the TV, and coming back from another app is faster.
- Down from Continue Watching lands on the poster right under the card.

## 2.0.1 — the Library scrolls like Apple TV
- One long, soft glide per press that keeps its speed when you hold Down, the selected row high on the page, rows
  built ahead, and a steady 60 fps on the TV (nothing is drawn under the page any more).
- Bigger focus zoom, a light shadow under every poster (deeper under the selected one), more room between rows, and
  posters loaded ahead into the cache. No more shake moving along a row, and the top of the page is never cut.
- Settings → Library: **poster size**, **posters in a row** and **space between posters**.

## 2.0.0 — smoother, faster navigation everywhere
- **Settings**: changing a look option (like *Settings background*) keeps your place and the remote stays in Settings;
  Right / OK always goes into the options (the dock behind can't take the remote any more). The section list fits
  on screen, and fast scrolling keeps the selected row steady instead of jumping.
- **Dock and Library**: opening and closing the dock is about a third lighter on the GPU, and fast Up from the
  Library stops at the dock instead of running on to the carousel and menu.

## 1.9.9
- **First-run setup**: a liquid-glass welcome — restore a backup, choose a look, sign in to Nuvio, Stremio, Trakt and
  Simkl with a QR code right there (✓ when connected), add catalogs from your phone, or *Later*.
- **Accounts in one place** (Settings → **Connections**): Nuvio, Stremio (QR or email), Trakt, Simkl (OAuth 2.0 device
  sign-in), TMDB, Home Assistant and cameras. Continue Watching from **Stremio** and **Simkl** too, catalogs from the
  Stremio account's add-ons. Removing a title here removes it in the app it came from.
- **Library**: opens with **Down from the dock** and scrolls up like Apple TV (Up from its top row goes back). A
  **Continue Watching** row with where each title came from (a dot in the app's colour), episode and progress inside
  the card — backdrop or poster shape, size. Asks before removing. Simkl *Plan to watch*.
- **Screensaver, rebuilt**: the [aerial-videos.netlify.app](https://aerial-videos.netlify.app) collections (Apple tvOS,
  Amazon Fire TV, Jetson Creative, Robin Fourcade) and your own videos, in **real 4K, HDR and Dolby Vision**, kept on the
  TV as they play. Fade between videos, shuffle or one video (with pictures of each), **◀ ▶ change the video, OK hides the
  info**. Clock, date, weather, place and TV info in **Apple** style (corner, size, how long) or **Netflix** style (lines
  one by one top left; red, white or black bar; hide when complete). Glassio can be **the TV's own screensaver** (in every
  app, via ADB); it no longer starts under another screensaver (#9).
- **Menu**: size, order (pick a row up with OK, move it with ▲ ▼), **TV info** under the weather (IP, CPU, GPU, RAM,
  storage), a **live camera** (RTSP / HLS, ONVIF search) with a LIVE badge, a screensaver page.
- **Dock**: fits fewer apps, can **hide** below the screen, sits in the **middle or as a column on the left** with your own
  background (#6), glass tiles in the open dock and the Apps folder (#8), **icon zoom** inside the glass or the whole tile,
  a soft **glow** in the app's colour or white (size adjustable).
- **Hold Home**: open apps like the Apple TV app switcher (▲ closes an app for real), a camera in the corner over any app,
  the Library or the menu.
- **Carousel**: *Surprise me* (a random mix from your catalogs, refreshed on its own), Apple-style **white logo**,
  + button toggle, **1280 enhanced** pictures, a bigger picture cache.
- **Backup and restore** of every setting, catalog, Library and account (Download/Glassio on the TV or from your phone).
  **Open Glassio when the TV starts**, **9 languages**, **Manage from phone** stays on after you leave the screen and has
  accounts, cameras and backup.
- Faster: the video background uses less than half the CPU, the dock opens and the Library scrolls at 60 fps, no logo flash
  before the screensaver, Wi-Fi coming back no longer jumps to Glassio.
- Settings reordered (Connections, Catalogs, Continue Watching, Library, Carousel, Dock, Menu, Clock & glass, Screensaver,
  Performance, Phone, System, About) with links between related sections; new defaults tuned on the Google TV Streamer.
