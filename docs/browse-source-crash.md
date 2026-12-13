# BrowseSourceScreen crash (external)

Crash: IllegalArgumentException, expected http or https scheme, thrown at BrowseSourceScreen URL parse.
Location: external Mihon/tachiyomi artifact, not this repo tree.
Impact: fatal crash when a source with a malformed base URL is opened.
Workaround: remove or update the offending source extension.
Fix path: upstream report or vendored dependency patch, out of scope for PIN-056.
