# Rivedi: design constants

Rivedi looks like its story cards: paper, ink and a touch of coral. The rules below are fixed. Check every change
against them. If a change needs to break one, ask the owner first.

## The five rules
1. **Neutral surfaces: ink, cream, greys. Posters bring the colour.** No surface, bar, sheet or container carries a
   hue. Anything that isn't ink, cream, grey or coral is a bug, except posters and colour taken from a poster
   (blurred backdrops).
2. **Coral is the one accent, for scores, voice and insights only.** Scores (Diary, title page, poster badges, the
   score slider, "Tap to rate"), the mic and recording view, waveforms, Rewind insights, pins, and small highlights
   (a card's "2 years ago", "A line you kept", error text). Never on surfaces, bars or large areas.
3. **Serif means "you said this" or "this is the film".** The bundled Newsreader (`QuoteFont`): the film's name on
   its title page and in the recording view, lines and quotes, memo transcripts, Rewind insight sentences, "Talk
   about it". Everything else is the app's sans (system or the chosen Google font).
4. **Blur only from posters.** Only where a poster is behind it: the title page header, the recording view, the
   Diary's card slot, the Tonight backdrop. No blurred bars, menus or sheets. Blurs are pre-blurred cached bitmaps
   (`PosterBackdrop(blur = …)`, `Images.blurred`), never a live `Modifier.blur`, so nothing costs frames at 120 Hz.
5. **Ticket and paper details, sparingly.** Story cards (Poster, Ticket, Placard), the year card, the launcher's
   ticket, the odd perforation. Not on everyday screens.

## Colours

### Brand (`Brand` in Waves.kt)
| Name | Hex | Use |
|---|---|---|
| Ink | `#0F0F11` | Dark mode's page and bars. Light mode's primary: Log, Add, Save, selected chips/segments/tabs. Text on coral. |
| Cream | `#EEE7DC` | Dark mode's primary: Log, Add, Save, selected chips/segments/tabs (never pure white). Story-card paper. Text in the recording view. |
| Coral | `#E2957A` | The accent: fills (badges, the mic, the score slider, insight bars), icons, large text, and any coral text on dark. |
| CoralDeep | `#C8664A` | Small coral text on light backgrounds (scores, highlights, errors), for contrast. |

### Light (`RivediLight` in Theme.kt)
| Role | Hex | Use |
|---|---|---|
| Paper (background, surface) | `#FAF9F6` | The page. Warm, very subtle: much nearer white than cream. |
| White (surfaceContainer, lowest, bright) | `#FFFFFF` | Cards, list rows, the tab bar, menus, log fields. |
| surfaceContainerLow | `#FCFBF9` | Rarely used; near white. |
| surfaceContainerHigh | `#EDECEA` | The search bar, unselected sort pills, "Tap to rate", mood tiles. |
| surfaceContainerHighest | `#E5E4E2` | Poster placeholders, unselected round actions. |
| secondaryContainer, surfaceVariant | `#E9E8E5` | Action cards, tonal buttons, neutral badges. |
| primaryContainer | `#E6E5E2` | The update card. |
| outlineVariant / outline | `#DAD9D6` / `#8A8A8D` | Dividers, outlines. |
| onSurface | `#1A1A1C` | Text. |
| onSurfaceVariant, secondary | `#5C5C5F` | Quiet text, icons. |
| primary / onPrimary | Ink / Paper | Main actions and selection. |

### Dark (`RivediDark` in Theme.kt)
| Role | Hex | Use |
|---|---|---|
| Ink (background, surface) | `#0F0F11` | The page. Pure black (`#000000`) when the Pure black setting is on. |
| surfaceContainerLowest / Low | `#0A0A0B` / `#151517` | Rarely used. |
| surfaceContainer | `#1B1B1E` | Cards, list rows, the tab bar, menus, log fields. |
| surfaceContainerHigh | `#252528` | The search bar, unselected pills, "Tap to rate", mood tiles. |
| secondaryContainer, surfaceVariant | `#2C2C2F` | Action cards, tonal buttons, neutral badges. |
| primaryContainer | `#2E2E31` | The update card. |
| surfaceContainerHighest | `#303033` | Poster placeholders, unselected round actions. |
| outlineVariant / outline | `#3A3A3D` / `#7C7C7F` | Dividers, outlines. |
| onSurface | `#EDEBE7` | Text. |
| onSurfaceVariant / secondary | `#AAA9A6` / `#B4B3B0` | Quiet text, icons. |
| primary / onPrimary | Cream / Ink | Main actions and selection. |

Secondary and tertiary are the same neutral grey: there are no secondary or tertiary hues.

### In code
- `MaterialTheme.colorScheme` for surfaces, text and the ink/cream primary.
- `Accent.text` for small coral text (CoralDeep on light, Coral on dark), `Accent.fill` / `Accent.onFill` for coral
  fills (badges, the slider), `Accent.selected` / `Accent.onSelected` for what's selected (`chipColors()`,
  `segmentColors()`), `Accent.action` for the FAB.
- `Brand.*` directly for the signature moments (recording, waveforms, insights, story cards).
- **Match wallpaper colours** (Settings → Look, off by default) swaps only the frame (surfaces, bars, buttons,
  selection) for the wallpaper's. Coral stays coral, and title pages keep their poster tint.

## Shapes and surfaces
- Material 3 Expressive components, shapes and motion. Pages, not bottom sheets, for browsing.
- Lists are Material list groups: rows of one block, big corners at the ends and small ones between, 2 dp apart.
- Text fields in the log are softly filled and borderless, so the log reads like a journal and not a form.
