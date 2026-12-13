## Kuroha contribution guidelines

+ If you want to **fix bugs** or **implement new features** that **already have an [issue](https://github.com/xrnix/Kuroha/issues):** please comment on the issue or assign it to yourself.
+ If you want to **implement a new feature:** open an issue or discussion first to ensure it fits the project.
+ In case you want to **add or fix a built-in manga source,** refer to the [parsers repository](https://github.com/Kotatsu-Redo/kotatsu-parsers-redo).

**Refactoring** and **UI/UX improvements** are welcome. Please keep the following principles in mind:

+ **Performance matters.** Keep database queries batched, avoid main-thread blocking, and prefer lightweight state updates.
+ Please **do not modify README or unrelated docs** unless fixing typos or outdated details.
+ **Avoid adding new dependencies** unless necessary—APK size and build speed matter.

## Debug builds and signing

All CI and local debug builds share one pinned debug key (`keystore/debug.keystore`, alias `androiddebugkey`, certificate SHA-256 fingerprint `87:BF:12:7F:D2:8C:4A:6A:1E:71:22:C9:B3:3B:65:95:C5:18:EA:CF:9D:24:C0:E4:76:AA:59:07:A9:56:EA:15`), so debug APKs upgrade in place over each other and preserve app data:

```
adb install -r app-debug.apk
```

Builds made before PR #6 used ephemeral auto-generated keys and need a one-time uninstall before installing a pinned-key build. Release builds use a separate key (`release.keystore` from CI secrets, falling back to the debug key only when no release keystore exists) and never upgrade over debug builds. Debug installs as `kuroha.xrnix.app.debug`; nightly keeps its own `.nightly` suffix.
