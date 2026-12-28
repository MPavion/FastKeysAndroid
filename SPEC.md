# FastKeys Android: spec

Last updated: 2026-12-28

## Purpose

An Android app for inserting saved text snippets into any app, with any keyboard. It can use the same snippets as FastKeys on Windows.

## Status

Version 0.21, last changed on 1 December 2026. It is installed by hand, not from the Play Store.

## What it does

- Opens a snippet list with a swipe from a screen corner or an edge tab.
- Expands short triggers while typing, with numbered choices when several snippets share one.
- Fills in dates, times, the clipboard and form fields.
- Reads a FastKeys (Windows) settings file, or a CSV file.
- Locks chosen snippets behind a PIN.

## How it works

- Written in Kotlin. It works as an Android accessibility service drawn over other apps.
- `SnippetService.kt` is the service, `MainActivity.kt` the settings, and `Store` holds the rules on what is locked or shown.
- Typing is read on the phone only and never leaves it.
- `CLAUDE.md` has the rules that must hold and notes on the FastKeys file format.

## Updating and releasing

- Raise `versionCode` and `versionName` in `app/build.gradle.kts` when behaviour changes.
- GitHub Actions builds the app on every push. A push to `main` also publishes a release with the app attached.
- The signing key comes from GitHub secrets, never from the repository. Keep the same key, or updates will not install over the old version.

## Known limits

- It is one-way: snippets from FastKeys can't be edited on the phone.
- Some games, terminals and custom editors do not work with typed triggers.
- The PIN hides snippets from casual view. It does not encrypt them.
- No releases can be built while GitHub Actions is unavailable.
- `CLAUDE.md` still says the repository is private and the signing key is committed. Neither is true now.
- There are no automated tests.

## What's next

Not recorded in the repository.
