# Snippet Popup

Swipe in from a screen corner while typing, pick a snippet, and it is inserted at the cursor.
Works with any keyboard (including patched Gboard). No keyboard replacement.

## Build
- Android Studio: open this folder, Run, or Build > Build APK.
- Or push to GitHub: the included workflow builds `app-debug.apk` (Actions > artifact).

## First run
1. Install and open the app.
2. Tap "Enable service" and turn on Snippet Popup.
   Android 13+ for sideloaded apps: if the toggle is greyed out, go to
   Settings > Apps > Snippet Popup > three dots > "Allow restricted settings", then retry.
3. Pick the swipe corner (default top right; bottom corners can clash with gesture navigation).
4. Add snippets, or import a CSV.

## Use
Focus any text field. A faint square appears in your chosen corner. Swipe diagonally inward
from it to open the picker. Tap a snippet to insert it. Tap outside or the cross to close.
Password fields are ignored.

## CSV format
```
abbreviation,expansion,group
sig,"Kind regards,
Martin",Email
addr,"1 Example Street, Southport",Personal
```
Header row optional. Multi-line text must be in quotes. Import merges by abbreviation.

## Sync
"Choose sync folder" mirrors `snippets.csv` into any folder (Syncthing, Google Drive, Dropbox).
Newer file wins when the app or picker loads; every save writes the file back.
On Windows, point the other end of the same synced folder at a converter from your
FastKeys export, or edit the CSV directly.

## Known limits (v0.1)
- No search box yet (the overlay cannot take keyboard focus without stealing it from the field).
- Fields that block ACTION_SET_TEXT fall back to clipboard paste.
- No abbreviation auto-expansion while typing yet.
