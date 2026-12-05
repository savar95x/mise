# Changelog

## [0.2.1] - 2026-12-05
- Opening a title or page now slides the whole screen across, with the old one moving away (like Hiatus's
  editor), instead of fading the new page in over the old one. The tabs keep their scroll position.
- Watchlist: the year under each poster is no longer clipped at the corner.

## [0.2.0] - 2026-12-04
- Film and show search now uses Wikipedia and Wikidata instead of TMDB: no token or account, open data, and it
  works on Indian networks that block TMDB. Results show Wikipedia's one-line description so same-named titles
  are easy to tell apart.
- Posters come from Wikipedia. They're lower resolution than TMDB's, so the story card shows the poster a little
  smaller, over a blurred copy of itself.
- The title page header is now a soft blur of the poster.
- Removed the TMDB setting.

## [0.1.0] - 2026-11-24
- First version: diary, watchlist, title pages, logging with voice memos and live transcription, state of mind,
  verdicts and optional scores, how you watched.
- Instagram story card (share, or save to Pictures/Mise).
- Optional Supabase sync (text only) and zip backup with voice memos.
- Six app icons in the family style (Settings → Look → App icon).
- In-app updates from GitHub Releases.
