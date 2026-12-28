# CLAUDE.md

Guidance for Claude (or any coding agent) working in this repo.

## What this is
FastKeys Android: an AccessibilityService overlay text expander. No keyboard replacement. It can read a
FastKeys (Windows) `.fdb` settings file directly, plus a local `snippets.csv`. Kotlin, AGP 8.5.2, Kotlin 1.9.24,
minSdk 26, compileSdk 34. No Android Studio needed: GitHub Actions builds the APK on every push
(artifact `FastKeysAndroid`, file `FastKeysAndroid.apk`). Pushes to the main branch also publish a GitHub release `v<versionName>` with the APK attached. Check the build with
`gh api 'repos/<owner>/FastKeysAndroid/actions/runs?per_page=1'`.

## Layout (app/src/main/java/com/martin/snippets)
- `Store.kt`: snippet list, CSV persistence, prefs, PIN and lock rules, `.fdb` cache and refresh.
- `Fdb.kt`: FastKeys `.fdb` parser (Kotlin port of `tools/convert_fastkeys.py`; keep the two in step).
- `SnippetService.kt`: the accessibility service and every overlay (suggestion bar, full-screen search,
  compact panel, fill-in form, PIN dialog).
- `MainActivity.kt`: settings screen and snippet editor, built in code (no XML layouts).
- `ProcessTextActivity.kt`: text-selection menu entries (manifest aliases CreateSnippetAlias and InsertSnippetAlias, toggled in settings via component enabled state).
- `Csv.kt`: CSV reader/writer.
- `Export.kt`: zip of one hand-built .xlsx per group (inline strings, no library) for FastKeys's Excel import.
- `Tokens.kt`: `{date}`, `{time}`, `{clipboard}`, `{cursor}` etc., resolved in `SnippetService.insert()` and `replace()` only.
- `tools/convert_fastkeys.py`: offline `.fdb` to CSV converter.

## Rules that must hold
- Items with `fk = true` come from the `.fdb`: never write them to the CSV, never edit them in the UI.
- The `.fdb` is re-parsed only when its modified time changes. A parse failure must leave the cache untouched.
- Locking is decided in one place, `Store.isLocked(s)` (per-snippet flag, trigger prefixes, groups).
  Do not check `s.sensitive` directly elsewhere. Locked snippets must not appear in search or show text until unlocked.
- Never hard-code a person's prefixes or groups. The default is nothing locked; rules are user-editable. The only exception is a one-off migration in `Store.loadRules` for v0.5 installs that already had a PIN.
- The FastKeys format is undocumented. Never write an `.fdb` back: edited files were rejected by FastKeys
  ("Not a valid FastKeys file") even for deletion-only changes. Phone to FastKeys sync is deliberately one-way.
- Use `Store.visible()` for the settings list and `Store.active()` (visible + current-app filter) in the service.
  `Store.appPkg` is set by the service from accessibility events.
- Word suggestions must never use locked snippets (`Store.buildWords` skips `isLocked`) and must not learn from typing.
- Backup (`Store.backupJson`) must exclude the PIN hash/salt and device-specific URIs (`NO_BACKUP`).
- Export must skip locked snippets unless the PIN was just entered, and restore %INPUT_..% from `Snippet.native`.
- `Store.shortTrigger` is display-only; matching and typing always use the full trigger.
- Groups are flat strings; `/` makes sub-groups in the picker only.

## FastKeys .fdb format notes
UTF-8, CRLF. Five blocks (Menus, Hotkeys and Macros, Snippets, Wordlists, Gestures), each ended by `∟`. The
Snippets block header is the group list `A|B|C`, then sections separated by `→` (one per group). Entry fields are
separated by `•`: on/off, trigger, text, flags, name (field 11), type (field 12: Send or Phrase File).
In text: `¶` is a newline, `♥` splits RTF from plain text, `{!}{#}{+}{^}` are escaped keys, `▬` separates
parts of `%INPUT_...%` and `%SELECT_...%`, and lines starting `/` are alternatives.

## Conventions
- British English in user-facing text. Keep the UI plain and short; do not rely on colour alone (the owner is colourblind).
- Bump `versionCode` and `versionName` in `app/build.gradle.kts` when behaviour changes.
- Commit trailers: follow the session's attribution instructions.
- `app/fastkeys.keystore` is committed on purpose: a fixed signing key so updates install over the old app. Never change or regenerate it (that forces an uninstall).
- Private repo. Do not commit real snippet data, PINs or the owner's `.fdb`.

## Spec

SPEC.md is the project's spec. Update it, and its Last updated date, in the same pull request as any change to what the project does, how it runs, its limits or what's next.
