# Rivedi: handoff for AI agents

Android **watch journal** for films and shows: a watchlist, a diary of every watch with private voice/text
thoughts, state of mind, a verdict tier and optional per-axis scores, and an Instagram story card that announces
the watch without revealing the review. Kotlin + Compose, package `dev.savar.rivedi`, minSdk 29 · targetSdk 36 ·
compileSdk 37. Owner: Savar Verma (GitHub `savar95x`), daily driver **OnePlus 13s, OxygenOS 16**, IST. Personal use.
Sibling projects with the same conventions: `savar95x/regista` (template for this repo), `savar95x/hiatus`,
`savar95x/minutia`, `savar95x/aria-player`.

## Golden rules
1. **Never change the signing key (`app/release.jks`, alias `mise`, password `mise1234`) or `applicationId`
   (`dev.savar.rivedi`).** Installed copies couldn't update. The app was called Mise (`dev.savar.mise`) until 0.8.0;
   the owner renamed it once, in 0.9.0, knowing it meant a fresh install (data moves by backup zip). The key and its
   `mise` alias/password were kept on purpose: same signature, nothing to gain from changing them.
2. **Every shipped change = version bump (`version.properties`) + `CHANGELOG.md` entry in the same push.**
   CI publishes `Rivedi X.Y.Z` with `Rivedi-X.Y.Z.apk` when the tag doesn't exist yet; otherwise it only build-checks.
3. **Commit as** `Savar Verma <102670483+savar95x@users.noreply.github.com>`.
4. **Reviews are private.** Only the optional "line for your story" ever appears on the card. The journal and its
   audio only ever go to the user's own Google Drive app folder (opt-in, `drive.appdata`, readable by Rivedi alone)
   or their backup zip. Never to a server the developer controls. (Supabase sync existed until 0.9.0; the owner
   removed it in 0.10.0 so there is one sign-in and nothing to host: don't bring it back.)
5. **The headline score is the rating; verdict tiers are retired (0.22, the owner's call).** The *first* score in
   Settings → Scores is the **headline** (Overall since 0.15, rated by hand; then Engagement = while watching and
   Memorable = a few days later, with a nudge on the watch card). It's what the Diary sorts and filters by, in
   `Band`s (8.5+, 7.5–8.4, 6.5–7.4, below 6.5, unrated). Scores are 0.0–10.0, always shown with one decimal ("8.0");
   the slider snaps to halves, − / + move a tenth. Keep it small beside the title: the owner rejected a big
   standalone number; there is no computed average. `Watch.tier` stays in the data model (read, written, synced,
   exported) so old verdicts survive, but nothing shows or edits it: don't bring the verdict chips back.
6. **Material 3 (Expressive), minimal copy, same look as the siblings** (Group rows, Page large top bar, pure black).
7. **Don't claim it works on a phone.** You can't run it. Ask for screenshots.

## Working loop (no Android SDK locally, gh may be unauthenticated)
GitHub Actions is the compiler. **Since Dec 2026 the owner wants every change on `main`** (each push with a new
version publishes an APK he installs to test): check it on a branch first if you like (e.g. `redesign`), then push
the same commit to `main` in the same turn. Branch pushes: `screenshots.yml` runs all unit tests + renders
screens and force-pushes PNGs, `gradle.log` and test XML to the orphan branch `shots`; `scripts/shots.sh` waits
for it via git and prints compile errors / failing tests. Merge to `main` to release; if the release build fails,
`build.yml` pushes its log to branch `ci-log`. Toolchain copied from Regista: AGP 9.5.1, Compose compiler plugin
2.4.21, BOM 2026.09.00, material3 pinned to 1.5.0-alpha27 for the Expressive APIs.

## Architecture (`app/src/main/java/dev/savar/rivedi`)
| File | What it does |
|---|---|
| `Model.kt` | `Title` (id `wd:<QID>` / `custom:<uuid>`, `qid`, `imdb`, poster = image URL; `countries`/`languages`/`people` QIDs stored for analysis, never shown), `Watch` (one sitting; rewatches are new watches; `precision` DAY/YEAR/UNKNOWN, shows: `seasons`/`whole`/`episodes`/`watching`; `scores` axis id → **Int tenths 0–100** (77 = 7.7, missing = unrated, never 0 as a stand-in), `scoredAt` axis id → time set (stamped in `Store.saveWatch`), `backfill` ("From memory"), `scaleVersion`, `context` dimension id → option **key**, `wanted`/`energy`/`effort`/`bestWith` keys), `Opts` (frozen option keys ↔ labels: never change a key), `Memo`, `Tier` (saved by enum name), `AxisDef`/`Axes`, `Watching`, `Preset`, JSON. `Title.endYear`/`ongoing`: a show's run (TVmaze status/ended, else Wikidata P582), shown by `Fmt.years` ("2022 – Present", "2008 – 2013", always in full: spaced en dash with no-break spaces, `Fmt.RANGE`; the owner found the unspaced dash shabby and "now"/"13" clipped). Rating starts at 1.0 (slider 10..100 tenths). `Title.pinnedAt`: pinned to the top of the watchlist (long-press a tile, or ⋮ on the title page); cleared whenever the title leaves the watchlist. **Format v2 (0.16):** writes `scores10` (tenths) *and* legacy decimal `scores` (for 0.15 readers, drop after 0.18); reads every older format (pre-0.6 enum keys, halves, decimals, labels); `ModelTest` pins each. Reading never bumps `updatedAt`, so a format change doesn't re-upload Drive. |
| `Store.kt` | All state as Compose state in `files/journal.json`; tombstones (`deleted`) so deletes sync. `merge()` = last write wins per item, memos unioned. Settings (speech language, axes order/switches, extra dimension options, presets) in prefs, not synced. `changed()` → `Drive.soon` (3 s debounce). |
| `Wiki.kt` | Film/show data, no key. **Search** (`Wiki.search`, suspend) asks in parallel and merges: full-text search limited by `hastemplate:"Infobox film"` / `"Infobox television"`, the completion suggester (`prefixsearch`, profile `fuzzy-subphrases`: typos, mid-title words), a re-spaced query for one long word ("spiderverse" → "spider verse"), and TVmaze; a typo (`~`) round if under 3 hits. Ranked by `matchScore` (exact / starts with / contains on `squash`ed titles, leading article ignored), then source position. Short description decides film vs show. Details from Wikidata claims (P57 director, P170 creator, P577/P580 year, P2047 runtime, P136 genre, P2437 seasons, P495 country, P364 language) + article intro. Owner rejected TMDB (licence terms, blocked on Indian ISPs): don't bring it back. |
| `Maze.kt` | TVmaze (CC BY-SA, no key, ~20 calls/10 s; credited with a link in Settings → About): show search and IMDb lookup. Shows take TVmaze's portrait poster (Wikipedia's lead image for a series is usually a wide title card); shows only TVmaze has become `custom:tvmaze-<id>` titles. Shows only, never films. |
| `Extras.kt` | Parses the few title-page extras from the Wikidata entity `Wiki.details` already fetched: Rotten Tomatoes/Metacritic (P444 by P447), trailer (P1651), IMDb id (P345). Saved on the `Title` (`scores`, `trailer`, `imdb`, `detailsAt`) so the page never waits or shifts; refreshed once a month on open. Owner rejected cast/crew/awards/more-by as "just a browser" and dropped the watchlist note: Rivedi is a logger, don't add encyclopedia sections. The page shows nothing about the story: no plot, no premise, and no tagline either (tried Wikiquote taglines in 0.5–0.7.1; owner found even those reveal too much). Don't bring any of them back. `Title.detailsV` < `Wiki.DETAILS_V` triggers a one-time refresh. |
| `Imdb.kt` | IMDb ratings from IMDb's non-commercial `title.ratings.tsv.gz` (Wikidata has none): downloaded weekly on unmetered networks only, scanned for the journal's IMDb ids into a small local map (`imdb-ratings.json`), not synced. |
| `Voice.kt` | `Recorder` (AudioRecord 16 kHz → Opus .ogg at 16 kbps via MediaCodec/MediaMuxer, AAC .m4a fallback, PCM tee), `Transcriber` (SpeechRecognizer with `EXTRA_AUDIO_SOURCE` pipe + segmented session, on-device first; Android 13+), `Pcm.decode` (transcribe a saved memo; `To16k` brings Opus's 48 kHz down), `Player`. Untested on hardware beyond CI: the recognizer path is the least certain piece and fails soft (memo still saved). |
| `Drive.kt` | All sync, in the user's own Google Drive app folder: Google Identity `AuthorizationClient` (scope `drive.appdata` + `email`, non-sensitive) and plain Drive REST v3. One JSON file per title/watch (`title-<id>.json`, `watch-<id>.json`, `appProperties.u` = updatedAt) beside the memo audio files; local index `files/drive-index.json` (ids, u, cursor), incremental `modifiedTime >` listings, a full listing daily (dedupe, orphan memos older than a week). Pull newer → `Store.merge`, push newer, then audio. Other phones download a memo on first play (`fetch`). Needs the Cloud setup below. |
| `Backup.kt` | Zip export/import of journal.json + memos (merge on import). |
| `Export.kt`, `Ladder.kt` | Export for analysis: one flat JSON via the file picker, schema in `docs/export-schema.md` (bump `Export.SCHEMA` on breaking changes). `Ladder`: the "nearest films on this score" line under each slider (sorted once, binary search). No analytics UI yet; that is the owner's later project. |
| `Story.kt`, `StorySheet.kt` | 1080×1920 story card drawn on a platform Canvas in the family palette, three `StoryTemplate`s (Poster, Ticket, Placard), all clear of Instagram's top bar and reply bar; Instagram ADD_TO_STORY intent with share-sheet fallback; save to Pictures/Rivedi. Opens by itself after a new log (`Nav.storyFor`) and from the title page's Story button: the card is the app's reason to exist, keep it discoverable and beautiful. |
| `JournalSettings.kt` | Settings → Scores (toggle/reorder/rename/add) and Settings → How you watch (options per dimension, saved setups). |
| `DiaryScreen.kt`, `WatchlistScreen.kt`, `TitleScreen.kt`, `LogScreen.kt`, `Search.kt`, `SettingsScreen.kt` | Screens. `MainActivity.kt` holds tabs (Diary · Watchlist · Settings) + a small route stack (`Nav`, `LocalNav`). **Look:** 0.21 restored the 0.18.3 screens after the owner found the 0.19–0.20 redesign (flat rows, a Library/Collection, a Timeline switch, folding sections, dense grid, year strips) ugly: keep the year card, rows in tonal Group shapes (`groupShape`, one LazyColumn item per row), the poster wall, rating order, the Watchlist's tiles. Don't bring the Library/Collection back. Diary views: List (default), Compact, Posters. **Lists are Material list groups** (as in Android 16's notifications: `Browse.Pill` with `groupShape(i, n)`, big corners at a section's ends, small between, `ListGap` = 2 dp), never free-floating cards. **Diary = watches you spent hours on; Watchlist = a herd that only grows** (owner, Dec 2026): Diary defaults to List (poster rows); the Watchlist defaults to Compact (one line: name, year/run on the right; prefs key "layout"), pinned titles keep their poster row. The Watchlist's List row: title + `YearLine` (shows add seasons), no director/runtime/"Added". **No bottom sheets for browsing:** the owner finds sheets jittery even at 120 Hz; Filter (`Route.DiaryFilter`/`WatchlistFilter`, `Browse.FilterPage`) and What to watch (`Route.WhatToWatch`) are pages. The search bar copies Aria's pill (56 dp, 4 + 12 dp before the icon, 14 dp after). The calendar was removed in 0.22 as noise. **Owner's direction (Dec 2026): minimal, only what makes the app useful; he dictates changes and wants them on `main` directly so each push releases.** |
| `Browse.kt` | Long-list helpers kept from 0.19–0.20 under the old look. **Filters are Apple-simple by the owner's ask:** the filter icon at the end of `SearchField` opens one `FilterPage` (Show segment, Rating band, Genre, Year watched / Length, then sort and view); the screen shows only `ActiveFilters` chips. Don't add a chip row or more facets back. `Genres.of` folds Wikidata genres into ~19 plain ones for display (compounds split, styles like "Flashback" dropped; stored data untouched). `narrow`/`facetOf` pure and tested (OR within a facet, AND across). Headings scroll with the list (`Indexer.header`; sticky headers were removed in 0.22: pinned under the collapsed bar they read as a second bar); `FastScroller` bubble labels from `Marks` (`Indexer.grid(mark = …)` marks rows, e.g. A–Z). `YearLine`: the same film/TV mark + year for both kinds. **Scale:** `Store.rewatchIds()` (one pass, cached), search haystacks prebuilt (the Diary's off the main thread, only while searching), names folded once for sorting; `ModelTest.scalesToThousands` (3,000 titles, 6,000 watches) guards it. |
| Launcher icon | One icon, the ticket (`ic_launcher_ticket`), on MainActivity itself. The owner removed the icon picker in 0.10.2: don't add switchable icons back. Drawables from `docs/icon/make.py --write` (family palette, ~80 px on OxygenOS, optically centred); never hand-edit them. |
| `Theme.kt`, `Fonts.kt`, `Components.kt`, `Updater.kt`, `Posters.kt`, `Fmt.kt`, `Http.kt` | Shared with the siblings: theme, Google Fonts, Group/NavRow/Page, GitHub Releases updater; poster cache (+ `PosterGlow`, the blurred-poster header). |

## Google Drive setup (owner's Google Cloud project, one time)
Drive sync only works once Google knows this app. In console.cloud.google.com: a project → enable **Google Drive
API** → **Google Auth Platform**: Branding (app name Rivedi, support email, developer email), Audience **External**,
**Testing**, with the owner's Gmail as a test user → Clients → **Create client → Android**, package
`dev.savar.rivedi`, SHA-1 of `app/release.jks`: `15:E0:C9:80:71:0E:94:C7:AC:98:7D:EA:57:1C:98:BA:93:33:28:89`.
No client id goes in the code. Until this is done the switch shows "isn't registered" (ApiException 10).

In Testing, Google ends each approval after 7 days: `Drive.needsConsent` turns on and Settings shows a one-tap
"Reconnect Google Drive"; memos wait on the phone meanwhile. Publishing to production removes that but needs a home
page and privacy policy on a verified domain the owner controls: drafts are in `docs/site/` for his Hugo site
(savar.is-a.dev/rivedi/, /rivedi/privacy/); is-a.dev is on the Public Suffix List, so savar.is-a.dev can be a
Search Console Domain property, verified by a TXT record added through a PR to is-a-dev/register.
