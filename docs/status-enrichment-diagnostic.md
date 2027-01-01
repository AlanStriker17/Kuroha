# Status enrichment match diagnostic

The opt-in JVM test `MangaBakaLiveDiagnosticTest` is the repeatable live diagnostic. It lives under
`app/src/test`, is skipped unless `STATUS_DIAGNOSTIC_CASES` is set, and is never part of the app
APK. It calls the production MangaBaka and MangaUpdates clients against their live APIs. Each line
starts with `STATUS_MATCH_DIAGNOSTIC` and contains the input, queried linked ID, title search hits,
match method, disambiguation signal, merged-record chain, final status, outcome, and reason.

Run one or more titles from the repository root (requires a configured Android SDK):

```sh
STATUS_DIAGNOSTIC_CASES='[{"title":"Naruto","sourceState":"ONGOING"}]' \
  ./gradlew :app:testDebugUnitTest --tests org.koitharu.kotatsu.status.MangaBakaLiveDiagnosticTest
```

Each case accepts:

| Field | Meaning |
| --- | --- |
| `title` | Required source title. |
| `altTitles` | Optional source alternative titles, tried after the primary title. |
| `sourceState` | State used to show the fallback result; defaults to `ONGOING`. |
| `statusSource` | Set to `manual` to exercise the manual-override skip path without requests. |
| `force` | Recorded in output; the manual guard still wins when true. |
| `linkedSource`, `linkedId` | Optional linked `mangabaka` or `mangaupdates` ID to try first. |
| `creators`, `year` | Optional duplicate-candidate evidence. |

This spread covers the live match paths, a no-match, a merged record, and a forced local 429:

```sh
STATUS_DIAGNOSTIC_CASES='[
  {"title":"Naruto","sourceState":"ONGOING"},
  {"title":"괴담출근","sourceState":"ONGOING","creators":["CarroToon"]},
  {"title":"Got Dropped Into a Ghost Story, Still Gotta Work","sourceState":"ONGOING","creators":["CarroToon"]},
  {"title":"Naruto (Official Colored)","sourceState":"ONGOING","linkedSource":"mangabaka","linkedId":"909"},
  {"title":"Naruto","sourceState":"ONGOING","linkedSource":"mangabaka","linkedId":"270"},
  {"title":"Uncatalogued Diagnostic Title 884201","sourceState":"PAUSED"},
  {"title":"Manual Override Example","sourceState":"ONGOING","statusSource":"manual","force":true}
]' ./gradlew :app:testDebugUnitTest --tests org.koitharu.kotatsu.status.MangaBakaLiveDiagnosticTest
```

The test also prints a mocked 429 case. It expects four HTTP attempts (initial request plus three
queue retries), a retryable `StatusHttpException`, and no status write.

## Current match rules

1. A previously linked MangaBaka or MangaUpdates ID is fetched before title search.
2. MangaBaka primary-title equality after `normalizedStatusTitle()` gets rank 2.
3. Alternative/native/romanized title equality after the same normalization gets rank 1.
4. Equal top-ranked candidates are disambiguated by an exact external cross-reference, then creator,
   then year. Ambiguity without evidence fails closed.
5. Once a selected MangaBaka record has lifecycle `state = merged`, the client follows
   `merged_with` to its canonical record and uses that record's publication `status`.

There is no `GuardedTitleMatcher`, fuzzy comparison, similarity score, threshold, or division in the
current code. The diagnostic reports score and threshold as `null`; it does not fabricate a fuzzy
pass or fail. A one-character near miss is rejected by exact normalized equality, as covered by
`StatusModelTest`. Empty normalized strings also never match.

MangaBaka `state` is lifecycle metadata only. Publication state is parsed from `status`; null or
unknown publication status produces no confirmed result. A manual status is skipped even when
`force` is true. A successful no-match updates only `last_status_check`; a retryable HTTP error
propagates to the worker, which retries without writing manga state. The live diagnostic does not
modify the database.

## Migration and schema (DB v32)

`DATABASE_VERSION = 32`. The status-related migration chain is:

- `Migration29To32_PublicationStatus` (29 -> 32)
- `Migration30To32_PublicationStatus` (30 -> 32)
- `Migration31To32_PublicationStatus` (31 -> 32)

Each adds the `publication_status` column to the `manga` table:

```sql
ALTER TABLE manga ADD COLUMN publication_status TEXT;
```

`publication_status` is independent of the reading `MangaState` stored in `manga.state`. The
`state` column and its enum are not touched by enrichment or by this migration. The schema
(`app/schemas/.../MangaDatabase/32.json`) keeps `state TEXT` unchanged and adds
`publication_status TEXT`.

### Strict MangaBaka publication mapping

`PublicationStatus.fromMangaBaka` (used by the MangaBaka client) is strict and maps only:

| MangaBaka `status` | `PublicationStatus` |
| --- | --- |
| `releasing` | `ONGOING` |
| `completed` | `COMPLETED` |
| `hiatus` | `ON_HIATUS` |
| `cancelled` | `CANCELLED` |
| anything else (including `upcoming`, `null`, unknown) | `null` |

`PublicationStatus.fromApi` (used by the MangaUpdates client) is a broader alias map with the
same four targets: ongoing/publishing/releasing/current/active/in_progress -> `ONGOING`,
completed/complete/finished/end/publishing_finished -> `COMPLETED`, hiatus/paused/on_hold/
on_hiatus/onhiatus -> `ON_HIATUS`, and cancelled/canceled/abandoned/discontinued ->
`CANCELLED`. Anything not listed maps to `null` (no confirmed result, prior value preserved).

Enrichment writes `publication_status` only. It never writes `manga.state`, so reading
state/progress is never overwritten.

### RENUMBER rationale

Versions 30 and 31 were inherited from the prohibited commit `562d705` ("feat(status):
on-device status enrichment (DB v30, Migration29To30_Status)"). To avoid a collision with
those inherited versions and to provide full upgrade paths from any database at v29, v30, or
v31, the status migration was renumbered to v32 with explicit 29->32, 30->32, and 31->32
migrations. No existing migration was edited; a new migration file was added.

## Verification

The v32 schema was re-exported from the final entity definitions and checked: `32.json` keeps
`state TEXT` unchanged and adds `publication_status TEXT`. `MangaDatabaseTest.migrateAll` and
`PublicationStatusMigrationTest` cover the 29->32, 30->32, and 31->32 upgrade paths and the
guarded ALTER idempotence.
