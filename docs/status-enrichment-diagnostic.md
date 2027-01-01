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
