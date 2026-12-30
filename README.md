<div align="center">

<img src="assets/logo.svg" width="76" height="76" alt="">

# Veil

**A calm, private home screen for Google TV and Android TV, with a phone companion.**<br>
Big artwork, what you're watching, your apps, and a store of open-source TV apps. No ads, no "recommended for you", no tracking.

[![Latest release](https://img.shields.io/github/v/release/trbrnt/Veil?include_prereleases&sort=semver&filter=v*&label=release&color=D9FF6B&labelColor=15171C&style=flat-square)](https://github.com/trbrnt/Veil/releases)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-D9FF6B?labelColor=15171C&style=flat-square)](LICENSE)
[![Android TV 9+](https://img.shields.io/badge/Android_TV-9%2B-D9FF6B?labelColor=15171C&style=flat-square)](#install)
[![Downloads](https://img.shields.io/github/downloads/trbrnt/Veil/total?label=downloads&color=D9FF6B&labelColor=15171C&style=flat-square)](https://github.com/trbrnt/Veil/releases)

[**Website**](https://trbrnt.github.io/Veil/) &nbsp;·&nbsp; [**Install**](#install) &nbsp;·&nbsp; [Features](#features) &nbsp;·&nbsp; [Where to watch](#where-to-watch) &nbsp;·&nbsp; [Store](#store) &nbsp;·&nbsp; [Phone companion](#phone-companion) &nbsp;·&nbsp; [Privacy](#privacy) &nbsp;·&nbsp; [Releases](https://github.com/trbrnt/Veil/releases)

<br>

<img src="screenshots/01-home.png" alt="Veil home screen: full-screen artwork of the show you're watching, Continue Watching and your apps" width="100%">

</div>

<br>

## Install

**Mi Box com a versão personalizada** · Baixe o APK assinado nas [releases deste repositório](https://github.com/edugrepo1-jpg/veil/releases/latest) e instale como atualização sobre o Veil existente. Depois dessa primeira atualização, o Veil consulta este repositório automaticamente. O Android pode pedir a confirmação da instalação.

**Celular Android** · Baixe o [Veil Mi Box oficial](https://github.com/edugrepo1-jpg/veil/releases/download/installer/veil-installer.apk). Ele pode ficar instalado ao lado do app da distribuição original, que conserva os próprios dados. Pareie o Veil Mi Box com a TV uma vez. As próximas versões do Veil Mi Box atualizam este mesmo app e preservam seu pareamento.

> [!NOTE]
> As instruções a seguir são da distribuição original. Veil is made and tested on the Google TV Streamer; reports from other TVs are very welcome in [Issues](https://github.com/trbrnt/Veil/issues).

<img src="assets/installer-app.png" align="right" width="290" alt="The Veil app on a phone, installing Veil on a TV: paired, connected, downloaded with the checksum verified, the TV's settings saved">

**Install it from your Android phone.** No computer, no cables, no keys: the **Veil** phone app does everything over Wi-Fi, and stays on as your [phone companion](#phone-companion) afterwards.

<a href="https://github.com/trbrnt/Veil/releases/download/installer/veil-installer.apk"><img src="assets/download-installer.svg" alt="Download the Veil app" height="54"></a><br>
<sub>Android app (APK) · free · open source ([`source/installer`](source/installer)) · always the latest version</sub>

1. **Turn on Developer options on the TV.** Settings › System › About, click *Build* 7 times. Then Developer options › **Wireless debugging** › *Pair device with pairing code*.
2. **Open the app and type the code.** It finds the TV by itself, saves its settings so everything can be undone, and installs the latest [release](https://github.com/trbrnt/Veil/releases) with its checksum verified. About two minutes.
3. **Set up Veil, right in the app.** Pick your tracker, ad blocking, weather and theme. From then on Veil **updates itself**, and so does the app.

<sub>Your phone may ask you to allow installing apps from your browser first. To remove Veil later, open the app, tap the gear and choose **Remove Veil**: it puts back the TV's own home screen, screensaver and settings.</sub>

<br clear="right">

<details>
<summary><b>No Android phone? Install from a computer instead</b></summary>
<br>

On a computer on the same Wi-Fi, run one command. It does the same steps; you finish by scanning the code on the TV with any phone.

```powershell
# Windows (PowerShell)
irm https://trbrnt.github.io/Veil/install.ps1 | iex
```

```sh
# macOS / Linux (Terminal)
curl -fsSL https://trbrnt.github.io/Veil/install.sh | bash
```

To remove Veil, run the same command and choose **Remove Veil**. The scripts are open source on the [`gh-pages`](https://github.com/trbrnt/Veil/tree/gh-pages) branch.

</details>

### Tested TVs

| TV or streamer | Android | Status |
|---|---|---|
| Google TV Streamer 4K | 14 | ✅ Works great (Veil is made on it) |

**Tried it on another TV?** [Tell us how it went](https://github.com/trbrnt/Veil/issues/new?template=1-tv-report.yml): it takes a minute and helps the next person.

<br>

## Features

<table>
<tr>
<td width="50%" valign="top">
<img src="screenshots/02-home-colours-from-artwork.png" alt="Continue Watching with colours from the artwork"><br>
<b>Continue watching, one press away</b><br>
<sub>Your progress from Trakt, Simkl, MDBList or WeTrakr. Press a show and it opens the exact episode in Nuvio or Stremio, ready to stream.</sub>
</td>
<td width="50%" valign="top">
<img src="screenshots/03-home-title-logo.png" alt="Title logo over full-screen artwork"><br>
<b>Cinematic artwork</b><br>
<sub>Full-screen art and title logos with a slow pan and zoom. The accent colour follows the artwork.</sub>
</td>
</tr>
<tr>
<td width="50%" valign="top">
<img src="screenshots/04-privacy-panel-nextdns.png" alt="Privacy panel with NextDNS stats"><br>
<b>One switch for ad blocking</b><br>
<sub>System-wide ad and tracker blocking with encrypted DNS (NextDNS or AdGuard DNS). Pause it for 15 minutes when a site breaks.</sub>
</td>
<td width="50%" valign="top">
<img src="screenshots/05-veil-menu.png" alt="The Veil menu"><br>
<b>Eight themes, your apps</b><br>
<sub>Pin and reorder your apps. Themes, glassy cards, soft UI sounds, snow in December.</sub>
</td>
</tr>
<tr>
<td width="50%" valign="top">
<img src="screenshots/07-music-synced-lyrics.png" alt="Synced lyrics in the screensaver"><br>
<b>Synced lyrics</b><br>
<sub>When music plays, the screensaver shows the album art with lyrics, word by word when available.</sub>
</td>
<td width="50%" valign="top">
<img src="screenshots/10-visualizer-1.png" alt="Music visualizer"><br>
<b>A visualizer that keeps the beat</b><br>
<sub>Picks out the kick, snare, hi-hats and vocals and locks onto the tempo. Landscape photos when nothing plays.</sub>
</td>
</tr>
</table>

**Made for weak TV hardware:** everything heavy is pre-rendered, and it's profiled on a real streamer. More pictures in [`screenshots/`](screenshots).

<br>

## This TV (local build)

This fork is tuned for a Xiaomi Mi Box S (Android TV 9) in Brazil, and almost all of its interface is in Brazilian Portuguese, the **veil** menu included. On a cold start the window shows the Veil icon on the dark background instead of a black screen.

**Home.** The hero has a slightly taller artwork block, a synopsis of up to four lines, the TMDB score ring (26 dp) with the TMDB credit, and a line with the age rating and genres. UniTV's season/episode suffix is left out of the hero's top line, while Continue Watching cards keep it. The app row shows only streaming apps, at most four: the most used over the last seven days first, then pinned apps, then the other streaming apps. Give Veil **usage access** for the ranking (on builds without that settings screen, grant it over ADB with `adb shell appops set dev.veil.launcher GET_USAGE_STATS allow`); the Veil menu can switch to the pinned-only order. Home shows app names in the glass shortcuts, with **Ao vivo** right after the apps when UniTV is installed and **Todos os apps** always at the end; launchers, file managers and other tools stay in the full app drawer. **Loja** is its own pill right next to the **veil** wordmark in the top bar (it is also in the Veil menu).

Choose **Esta TV** (This TV) as the Continue Watching source to see viewing from this TV only: up to three recent YouTube videos (from BirdyTV or YouTube), and for both Netflix and UniTV the latest movie and the latest series (or the two newest of one kind when only one exists). Live channels no longer appear in Continue Watching. Cards open their source app; there are no app shortcut cards at the end of the row. The last card is **Onde assistir**, available whenever TMDB is configured; selecting it puts its backdrop behind the Home hero.

For Netflix, download the CSV from **Netflix → Profile → Watch history → Download All**. Pair a phone using **Controle pelo celular** (Phone companion) in the Veil menu, then open **Mais → Histórico da Netflix** (More → Netflix history) in the companion and import the CSV there. A new import replaces the previous Netflix titles. The CSV provides titles, dates and the film/series type; Veil keeps them on the TV and uses TMDB for artwork, without changing the type from the CSV. A card opens Netflix, where you can find the title and resume playback.

**Ao vivo e histórico do UniTV.** O Veil registra o que está visível enquanto você usa o UniTV. O catálogo de canais fica salvo. Ao selecionar um filme ou uma série, o Veil tenta o link direto. Quando o UniTV não oferece um link, uma tela de progresso cobre a busca pelo título no Histórico. Use **Voltar** para cancelar. Ao escolher em **Ao vivo**, o Veil confere se o UniTV está no canal selecionado. [Logo da Globo](https://commons.wikimedia.org/wiki/File:TV_Globo_logo_(April_2025).png) e [logo do SBT](https://commons.wikimedia.org/wiki/File:Logotipo_do_SBT_(2025).png).

**Automatic check** in the Veil menu also checks the Birdy Patches releases when BirdyTV is installed. A newer stable patch for the BirdyTV build used by this fork appears in the Veil menu. Applying that patch requires building and signing a new BirdyTV APK. Mi Box builds signed by this repository update through its GitHub Releases.

## Where to watch

The last card in Continue Watching opens **Onde assistir** ("Where to watch"), a Google TV-style guide to what is streaming in Brazil. It uses **TMDB** in pt-BR for the catalogue, artwork, age rating and genres, and **TMDB Watch Providers** (JustWatch data) for availability in Brazil.

The screen fills with the focused title's backdrop, and the detail panel starts 52 dp below the top bar rather than against the **veil** wordmark. Above the poster rail it shows the title logo or name, then one left-aligned metadata line (5 dp apart, with 48 dp of height reserved so the synopsis keeps its place) that groups the year, the age rating (Brazilian, falling back to the US rating), the genres and a **22 dp TMDB badge** inline on that same line (`ano · [classificação] gêneros  84%`): a dark disc with a thin white hairline, a muted track, a round-capped progress arc with glow starting at 12 o'clock, and the ExtraBold percentage with a smaller raised `%`. The arc, glow and track take the title's colour read from its backdrop when **Cores da capa** (colours from the artwork) is on, gliding to it over 1.1 s, and fall back to the theme accent; the disc and hairline stay fixed. There is no textual **TMDB** credit next to it — screen readers announce `Avaliação TMDB 84 por cento`. Below come the synopsis and where to watch:

| | |
|---|---|
| **Installed stores first** | Stores that have the title and are installed on this TV carry a **Você tem** badge. OK opens only that store's own app, never another one; if it cannot open, a toast says so. No title deep link is tried, so the app opens at its home screen. TMDB provider IDs are mapped to Brazilian Android TV packages (Netflix, Prime Video, Disney+, Max, Globoplay, Apple TV, Paramount+, Crunchyroll and YouTube; YouTube prefers BirdyTV when installed) |
| **Provider pills** | One row of fixed **56×38 dp** capsules, 10 dp apart, each with a **32×24 dp** logo box (`ContentScale.Fit`) over a dark surface tinted from the brand palette (78 bundled logos, 55 surfaces; resold plans reuse their parent store's logo). A store without a bundled logo falls back to the installed app's icon or TMDB's provider logo in the same box. The **ONDE ASSISTIR** label is centred over the row of pills, and the label-and-pills block sits 45 dp in from the panel edge, 3 dp lower than before |
| **Everything else is a quiet list** | Stores that are not installed are grouped as **ASSINATURA** (subscription), **GRÁTIS** (free), **COM ANÚNCIOS** (with ads), **ALUGAR** (rent) and **COMPRAR** (buy). They are informative and cannot be opened from here |
| **Nothing installed?** | The screen says "Nenhum desses apps está instalado nesta TV." and still lists where the title is available |
| **Unavailable or offline** | "Não está disponível para streaming no Brasil." when TMDB knows no Brazilian store; a "Tentar de novo" pill when the lookup fails |
| **One entry per store** | TMDB sometimes lists the same service under several plans or variants (for example Netflix and "Netflix Standard with Ads"). Veil collapses them into one canonical store, so a title shows a single icon and name per store — Netflix, Prime Video (including "Amazon Video"), Max/HBO Max, Apple TV, YouTube and Paramount+ variants map to the main store, and unknown IDs are matched by normalized name. Resold "… Amazon Channel" offers are left out when the parent store is listed for the same title; when one appears alone it is shown as "[Store] (canal Amazon)" and never counts as installed or opens Prime Video |
| **Latin titles** | Titles come from TMDB in pt-BR; when the localized title has no Latin letters and the original title does, Veil shows the original Latin title (for example "किंग" → "King") |

The screen draws no credit or notice footer: the poster rail sits 28 dp above the bottom edge, and the data credits stay in the **Credits** section below (Veil still keeps the JustWatch/TMDB attribution and TMDB notice strings in its data layer). The catalogue (TMDB `trending/all/week`, falling back to popular movies and shows when trending fails) is cached for 6 hours in `watchnow.json`; each title's providers are cached for 72 hours in `watchnow_providers.json`. The cache keeps TMDB data only, and installed apps are re-read when Veil resumes and when a package is installed or removed. The old film shelf ("A Estante"), with its own genres, kept/hidden films and **Seen it**, has been replaced by this screen.

<br>

## Store

<img src="screenshots/13-store.png" alt="The Veil Store: open-source TV apps in sections like Home & photos and Tools, each with its own banner" width="100%">

Open-source TV apps, one press away. The **Store** button next to the Veil menu installs them straight from each developer's own GitHub releases and keeps them up to date. No Downloader app, no typing URLs, no account.

| | |
|---|---|
| **Checked twice** | Every new release is checked before it's listed (checksum, the developer's own signing key, the app's name), and the TV checks the download again before installing. A release signed with a different key is never offered |
| **Updates itself** | Apps the Store installed update quietly in the background (Android 12 and newer), never while you're using them. On older Android, press Update |
| **Leaves your apps alone** | An app you got from Google Play or another store keeps updating there; the Store never replaces it or installs an older version over a newer one |
| **The right file for your TV** | 32-bit or 64-bit, picked automatically |
| **Downloader codes and web links** | Got a code from a guide or video? Enter it at the top of the Store, no Downloader app needed. You see where it leads before anything is downloaded, and what the app really is before it's installed. These apps aren't checked by Veil, so Android always asks you to confirm |

<details>
<summary><b>The 37 apps in the Store</b></summary>
<br>

- **Watch:** TizenTube, SmartTube, NewPipe, Flow, Nuvio, Nuvio Arc, Nuvio KE, CloudStream, Jellyfin, Wholphin, Streamyfin, Moonfin, Nova Video Player, Just Player, mpv, Next Player, SmartTwitchTV, M3U, StreamVault
- **Listen:** Kreate, RadioDroid
- **Play:** Moonlight, Artemis, Lemuroid
- **Home & photos:** Immich, Home Assistant, Aves
- **Tools:** TV Bro, LocalSend, Syncthing, LeanKeyboard, Material Files, SD Maid SE, Key Mapper, Mouse Toggle, Proton VPN, Tailscale

In the Store, each section is sorted by GitHub stars, shown on every app.

The list is [`store/catalog.json`](store/catalog.json). A [GitHub Action](.github/workflows/store.yml) checks each app's new releases every 6 hours and publishes [`store.json`](https://github.com/trbrnt/Veil/blob/data/store.json) on the `data` branch, which Veil reads. Missing an app? [Suggest it in Issues](https://github.com/trbrnt/Veil/issues): it needs APKs in its GitHub releases and to work with a remote.

</details>

<br>

## Phone companion

<img src="assets/companion.png" alt="The Veil phone companion: a remote with a D-pad and typing, search that opens titles on the TV, and the More menu with settings, ad blocking, sleep timer, music, photos, guests, backup and updates" width="100%">

Your phone becomes a second screen for the TV. On the TV, open the **Veil menu → Controle pelo celular** (Phone companion) and scan the code (or type its 6-digit code in the Veil app). It works on **any phone**, iPhone included, in the browser; on Android the **Veil app** opens straight to it.

| | |
|---|---|
| **Playing** | Artwork, play/pause, skip, seek and TV volume for whatever is playing, in any app. Synced lyrics for songs |
| **Watch** | Your Continue Watching. Tap to play on the TV, mark watched or remove |
| **Remote** | A smooth D-pad, Back, Home and Ambient, and **typing into the TV's search fields** from your phone's keyboard. Open any app on the TV |
| **Search** | Find a movie or show and play it, or open its page, in Nuvio or Stremio |
| **Share to TV** | Share an IMDb, TMDB, Trakt or Letterboxd link from any app on Android and it opens on the TV |
| **More** | All of Veil's settings, ad blocking (pause, stats), a sleep timer, music & visualizer, **your own photos** in Ambient, guest invites, backup & restore, updates |

**Stays at home.** The phone talks straight to the TV over your Wi-Fi: no cloud, no account, no Veil server. The TV only answers devices on your home network, and only phones you paired. Guests get a time-limited invite with just the remote, what's playing and search; "Forget phones" on the TV signs every phone out.

<br>

## Privacy

- **No accounts, analytics, ads or Veil servers.** The TV talks to each service directly over HTTPS.
- **Your tracker login stays on the TV**, in Veil's private storage, excluded from Android backups.
- **Where-to-watch lookups stay on the TV.** The catalogue and provider results are cached locally (6 and 72 hours); installed apps are read on the TV only to mark "Você tem".
- **The YouTube lookup sends only the title.** When YouTube or BirdyTV plays, Veil searches that title on YouTube to find the video's link and thumbnail; the channel is never sent, and a title without a confident match stays without a deep link.
- **Ad blocking is off until you turn it on.** It uses Android's built-in Private DNS, so it covers every app.
- **Nothing on the TV's system is removed.** Google's own home screen stays installed.
- **The Store installs only what you pick.** Listed apps come from their own GitHub releases, signed by their own developer. Apps from a Downloader code or web link come from wherever it leads, and aren't checked by Veil.
- **The phone companion stays on your Wi-Fi.** Paired phones get a key the TV keeps only as a fingerprint; your photos are stored on the TV only, with location and camera details removed.
- **The local installer does not upload installation reports.** Its diagnostic log can be shared manually.

<details>
<summary><b>What Veil talks to, and why</b></summary>
<br>

| Service | What it gets |
|---|---|
| **TMDB** | Titles of what you're watching, to get artwork, age rating and genres. For **Onde assistir**: trending and popular lists in pt-BR, details of the titles you flip past, and streaming availability in Brazil from TMDB Watch Providers (JustWatch data). The catalogue and provider lookups are cached on the TV for 6 and 72 hours |
| **Trakt, Simkl, MDBList or WeTrakr** | Only the one you connect: reads your progress with your own login. Changes something only when you ask (mark watched, remove from Continue Watching), all undoable on the service. Checks "last activity" at most once a minute and fetches only what changed |
| **Open-Meteo** | Your chosen city, for the weather |
| **LRCLIB** | The song currently playing (title, artist, album, length), for lyrics |
| **YouTube** | When YouTube or BirdyTV is playing, the video's title only (never the channel), sent once per video as a search on `youtube.com/results`, to find the video's ID for the deep link and thumbnail. Without a confident match, the item stays without a deep link or thumbnail |
| **Wallhaven** | Plain searches like "Iceland" or "storm clouds", for the Ambient photos. Nothing about you. Switch Ambient to Continue Watching to stop it |
| **NextDNS API** | Your blocked-tracker stats, if you use NextDNS |
| **GitHub** | Once a day, checks for a newer Veil and Birdy patch when applicable. Nothing about you. Can be switched off in the Veil menu. The Veil phone app checks for its own updates the same way. The Store reads its app list from GitHub every few hours, and downloads the apps you install or update from their developers' GitHub releases |
| **AFTVnews** and the site a code or link leads to | Only when you enter a Downloader code or web link in the Store: the code, then a normal visit to that site (its front page too, for a description) and the download. No scripts, ads or cookies are loaded. For GitHub links, GitHub is asked for the project's description and picture |
| **Your phone** (companion) | Only over your home Wi-Fi, only paired phones. Posters in the phone's search load from TMDB's image server |

</details>


<details>
<summary><b>Permissions, and why</b></summary>
<br>

A TV can't ask for these with a pop-up, so the installer grants them over ADB.

| Permission | What it's for | What it does **not** do |
|---|---|---|
| Home screen + Home-button helper (accessibility) | Makes the remote's Home button open Veil. For the phone companion: the D-pad, Back, and typing into the text field you're on | Sees only the Home key and which app is in front. Reads only the focused text field, and only when you type from your phone (never password fields). This TV also reads UniTV’s channel name and history; during history sync, the next key stops it |
| Notification access | "Now playing" (song, artist, cover) from media apps | Ignores the contents of your notifications |
| Audio (RECORD_AUDIO) | The visualizer reads the TV's **output** loudness | No microphone. Nothing is recorded, stored or sent |
| Secure settings | Turns Private DNS blocking on and off; keeps the Home helper on | Nothing else |
| Install packages | Veil's own updates from GitHub, and the Store's apps (checksum and the developer's signing key checked) | Installs nothing you didn't pick in the Store; updates only the apps the Store installed by itself |
| Uninstall requests | **Remove** in the Store opens Android's own "Uninstall?" window | Removes nothing without your OK |

</details>

<br>

## Visual standard

The UI follows [`PADRAO-VISUAL-VEIL.md`](PADRAO-VISUAL-VEIL.md) (in Brazilian Portuguese), the reference checklist used by the visual inspector: 48 dp content margins on the navigation and immersive screens (72 dp side margins with 48 dp top and bottom on **Pareie seu celular** and **Configure o Veil pelo celular**), the compact and full **TopBar** variants (compact on Home, Onde assistir and Ao vivo; full on Todos os apps and Loja), colour and alpha tokens, Manrope typography, focus and selection rules, and the reporting scale in §10: **BLOQUEANTE**, **FORA DO PADRÃO**, **COSMÉTICO** and **OK**.

<br>

## Versão para Mi Box

Esta versão inclui as alterações sob medida para a Mi Box e parte do [Veil original, commit `7ec055b`](https://github.com/trbrnt/Veil/commit/7ec055b97ed3beba7750a2b3749268347c359efc).

## Compilação no GitHub Actions

O workflow [Build e testes Android](https://github.com/edugrepo1-jpg/veil/actions/workflows/android.yml) compila o launcher da TV e o app do celular no GitHub. Ele executa os testes locais à JVM e o Android Lint dos dois módulos. Os APKs de teste ficam em **Artifacts** na página da execução bem-sucedida.

Os APKs de teste usam a assinatura de depuração do runner. Os APKs de atualização saem no workflow [Release do Veil](.github/workflows/release.yml) com a mesma assinatura da versão distribuída para a Mi Box e com o pacote `dev.veil.launcher`.

Para publicar pelo GitHub, aumente o número em [`.github/veil-release-version`](.github/veil-release-version) na branch `main`. O workflow compila, testa e valida pacote, versão e certificado antes de publicar. Também é possível executar manualmente em **Actions → Release do Veil**, com notas de versão e opção de rascunho.

## Build from source

Most people should use the installer above. If you want to change the code, this local build compiles with JDK 21 and Gradle 8.10.2, plus the Android SDK (the upstream notes in [`AGENT_INSTALL.md`](AGENT_INSTALL.md) still mention JDK 17).

<details>
<summary><b>Building it yourself</b></summary>
<br>

```sh
cd source
cp keys.properties.example keys.properties   # optional keys, see below
./gradlew assembleRelease                    # → app/build/outputs/apk/release/app-release.apk
```

No keys are required: the build uses Veil's shared TMDB and tracker apps, and everything personal is set on the TV with the phone setup. Optional keys go in `source/keys.properties` (git-ignored):

| Key | For |
|---|---|
| `TMDB_KEY` | Your own TMDB app instead of the shared one |
| `TRAKT_CLIENT_ID`, `SIMKL_CLIENT_ID`, `MDBLIST_CLIENT_ID`, `WETRAKR_CLIENT_ID` | Your own tracker app instead of the shared one |
| NextDNS profile + API key | NextDNS blocking and the blocked counter |

A build from source is signed with your own key, so it can't take official updates; switching to an official release later means uninstalling first.

**Using an AI coding agent?** Give it this repo and ask it to follow [`AGENT_INSTALL.md`](AGENT_INSTALL.md): it builds, installs and grants permissions step by step, backs up the TV first and writes an undo script.

</details>

<br>

## Credits

<details>
<summary>Services, fonts and trademarks</summary>
<br>

- Built with [Claude Code](https://claude.com/claude-code). Kotlin + Jetpack Compose for TV.
- Artwork, logos, film and show lists, ratings, age ratings, genres and streaming availability from [TMDB](https://www.themoviedb.org); watch provider data via [JustWatch](https://www.justwatch.com). *This product uses the TMDB API but is not endorsed or certified by TMDB.*
- Watch progress from [Trakt](https://trakt.tv), [Simkl](https://simkl.com), [MDBList](https://mdblist.com) or [WeTrakr](https://wetrakr.com). *Veil uses Trakt but is not endorsed or certified by Trakt.* The four services' icons are shown on the Connect screen only to identify them.
- Lyrics from [LRCLIB](https://lrclib.net), weather from [Open-Meteo](https://open-meteo.com) (CC BY 4.0).
- Ambient photos from [Wallhaven](https://wallhaven.cc), shown straight from its servers and never stored in this repo. They belong to their photographers; Veil keeps only real photos (checked by their tags) from the SFW, General category.
- QR codes are made on the TV with [ZXing](https://github.com/zxing/zxing) (Apache-2.0).
- The Veil phone app installs Veil over wireless debugging with [libadb-android](https://github.com/MuntashirAkon/libadb-android) (GPL-3.0-or-later or Apache-2.0), [Conscrypt](https://github.com/google/conscrypt) (Apache-2.0) and [Bouncy Castle](https://www.bouncycastle.org) (MIT-style license).
- [Manrope](https://github.com/sharanda/manrope) font, SIL Open Font License 1.1 ([`licenses/OFL-Manrope.txt`](licenses/OFL-Manrope.txt)).
- Store logos on **Onde assistir**: the [Minimal TV Icons](https://github.com/Mortisshadow/minimal-tv-icons) package by Mortisshadow, MIT License (© 2026 Mortisshadow, [`licenses/MIT-Minimal-TV-Icons.txt`](licenses/MIT-Minimal-TV-Icons.txt)). The other store logos are official trademarks of their services, shown only to identify each store, and were taken from TMDB's provider tiles; the Arte logo came from Wikimedia Commons.
- Google TV and Android TV are trademarks of Google LLC. NextDNS, Trakt, Simkl, MDBList, WeTrakr, TMDB, JustWatch, Wallhaven, IMDb, Letterboxd, Spotify, Nuvio and Stremio are trademarks of their owners. Veil isn't affiliated with any of them.

</details>

## License

[GPL-3.0](LICENSE). Use, change and share Veil freely; if you share a modified version, it has to be open source under the same license.
