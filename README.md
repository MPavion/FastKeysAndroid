# Snippet Popup

Swipe in from a screen corner or edge tab while typing, pick a snippet, and it is inserted at the cursor.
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

## Edge tab and full-screen search
A small tab sits on the screen edge (right by default) while a text field is focused. Swipe it inward
to open a full-screen search with its own keyboard. Type to filter by trigger, name, group or text;
tap a result and it is inserted at the cursor where you left off. Back or the cross closes it.
In the app you can show the corner square, the edge tab, or both, pick the edge side, and choose
whether the corner swipe opens the compact list or the full-screen search.
If Android's back gesture grabs the tab, touch it nearer the middle of the strip, or switch the edge
side; on gesture navigation the tab asks Android to leave its area alone.

## Typed triggers and numbered choices
Every snippet can have a trigger (the old FastKeys abbreviation). While you type:
- A trigger shared by several snippets (e.g. `zmob`, 8 phone formats) shows a numbered list above
  the keyboard. Type the digit straight after it (`zmob3`) or tap a row.
- A trigger with one snippet expands when you type a space or punctuation after it
  (switch off in the app: "Auto-expand single triggers on space").
- Triggers match whole words, case-insensitively, so `afaik` inside another word is left alone.
- To make your own set of choices, give several snippets the same trigger.
- If your triggers carry a prefix from another tool (such as `z` on the desktop), use
  "Remove prefix from all triggers" in the app.
Typing events are read locally by the accessibility service and never leave the phone.

## CSV format
```
abbreviation,expansion,group,trigger
Sign-off,"Kind regards,
Martin",Email,zsig
Home address,"1 Example Street, Southport",Personal,zaddr
```
`abbreviation` is the display name. Header row and the `trigger` column are optional. Multi-line text must be in quotes. Import merges by abbreviation.

## Importing from FastKeys
`tools/convert_fastkeys.py` converts a FastKeys `.fdb` export and `.fkp` phrase files to CSV:

```
python3 -I tools/convert_fastkeys.py --fdb "Team Sharing Texts.fdb" --out out
```

Add `--strip-prefix z` to drop a trigger prefix. Credentials and government/tax IDs are skipped.

## Sync
"Choose sync folder" mirrors `snippets.csv` into any folder (Syncthing, Google Drive, Dropbox).
Newer file wins when the app or picker loads; every save writes the file back.
On Windows, point the other end of the same synced folder at a converter from your
FastKeys export, or edit the CSV directly.

## Known limits
- Fields that block ACTION_SET_TEXT fall back to clipboard paste.
- After a full-screen search pick, some apps will not take focus back; the text is then pasted via the clipboard.
- Typed triggers use accessibility text events; a few apps (some games, terminals, custom editors)
  do not report text and will not expand.
- Replacing text resets rich-text styling inside the field being edited.
- Digit picks only work for a trigger with 2 to 9 variants; more than 9 are tap-only.
