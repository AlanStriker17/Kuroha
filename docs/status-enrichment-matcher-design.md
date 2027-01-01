# Status Enrichment — Matcher Design

## Scope

On-device status enrichment for migrated manga: when a manga moves from an
unavailable/dead source to a replacement source, its chapters must be remapped
to the new source's chapter list, and its reading status (from MangaBaka /
MangaUpdates) must be refreshed and persisted.

## ChapterMigrationMatcher

`app/src/main/kotlin/org/koitharu/kotatsu/alternatives/domain/ChapterMigrationMatcher.kt`

Pure Kotlin (no Android dependencies). Picks the replacement chapter for a
migrated manga on a single branch.

### Resolution order

1. **Exact volume + number** — candidates with `volume == old.volume &&
   number == old.number` (only when `old.number > 0`).
2. **Normalized title** — lowercase, strip `chapter` / `ch` word tokens,
   replace non-alphanumeric runs with spaces, collapse whitespace, preserve a
   `.` between digits (e.g. `5.5`).
3. **One-shot** — `old.number <= 0`, `oldCount == 1`, exactly one candidate
   whose `number <= 0`.
4. **Tie-break** among several exact/title candidates: prefer matching
   `scanlator`, then closest `abs(uploadDate - old.uploadDate)`.
5. **Null** when nothing matches.

### `match(old, candidates, oldCount): MangaChapter?`

- `old`: chapter on the dead source.
- `candidates`: chapters on the replacement source (same branch).
- `oldCount`: chapter count on the old source (used for the one-shot rule).

Returns the chosen replacement chapter, or `null`.

### `pickBest(old, tied)`

`minWithOrNull(compareBy(scanlator-match-first, abs(uploadDate delta)))`.

### `normalizeTitle(title)`

Lowercases, removes word-boundary `chapter`/`ch` tokens, converts punctuation
to spaces (keeping `.` between digits), collapses whitespace, trims. Blank
input yields blank output (caller treats blank as no title match).

### Test coverage

`app/src/test/kotlin/org/koitharu/kotatsu/alternatives/domain/ChapterMigrationMatcherTest.kt`
covers: numbered volume/number match, unnumbered title match, one-shot single
chapter, duplicate-number scanlator preference, closest-upload-date tie-break,
two unnumbered specials mapping to distinct chapters, empty normalized title
→ null, no match → null, dot-between-digits preserved, Japanese title match.

## DB migration — v29 → v30

`app/src/main/kotlin/org/koitharu/kotatsu/core/db/migrations/Migration29To30_Status.kt`

Adds four nullable columns to `manga`:

| Column | Meaning |
|---|---|
| `last_status_check` | epoch ms of last enrichment check |
| `status_source` | `STATUS_SOURCE_MANUAL` / `STATUS_SOURCE_MANGABAKA` / `STATUS_SOURCE_MANGAUPDATES` |
| `external_id` | external catalogue id |
| `external_source` | source of the external id |

## Status enrichment flow

`app/src/main/kotlin/org/koitharu/kotatsu/status/StatusRepository.kt` (`@Singleton`)

`enrich(manga, newChapterAppearedSinceLastStatusCheck = false)`:

1. Load `MangaEntity`; return if absent.
2. Skip refresh unless due (see staleness rules below).
3. `findStatus(externalId, externalSource, manga)`:
   - If `externalSource` is set, lookup by id on the matching client
     (MangaBaka / MangaUpdates).
   - Otherwise fall back to title search across `manga.title` + `altTitles`,
     trying MangaBaka then MangaUpdates for each title.
4. On result: `updateStatus(id, state.name, now, externalSource)` +
   `updateExternalIds(id, externalId, externalSource)`.
5. On null result: `updateStatus(id, entity.state, now, entity.statusSource)` (refresh timestamp only, preserve state/source).

### Staleness (`isStatusRefreshDue`)

- `statusSource == STATUS_SOURCE_MANUAL` → never refresh (manual overrides preserved).
- Otherwise due when state-based interval elapsed since `lastStatusCheck`, or a
  new chapter appeared since the last check.

## Related

- `ScrobblingStatusUi.kt` — reader scrobbling status UI.
- `StatusModel.kt`, `MangaBakaClient.kt`, `MangaUpdatesClient.kt` — status
  models and catalogue clients.
- `KotatsuMangaMigrator.kt` / `KotatsuMigrationManager.kt` — source migration
  orchestration that feeds candidates to the matcher.

## Acceptance (phase1)

See `docs/phase1-acceptance.md`.
