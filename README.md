# FastKeys Android

Swipe in from a screen corner while typing, pick a snippet, and it is inserted at the cursor.
Works with any keyboard (including patched Gboard). No keyboard replacement.

## Build
- Android Studio: open this folder, Run, or Build > Build APK.
- Or push to GitHub: the included workflow builds `app-debug.apk` (Actions > artifact `FastKeysAndroid-debug`).

## First run
1. Install and open the app.
2. Tap "Enable service" and turn on FastKeys Android.
   Android 13+ for sideloaded apps: if the toggle is greyed out, go to
   Settings > Apps > FastKeys Android > three dots > "Allow restricted settings", then retry.
3. Pick the swipe corner (default top right; bottom corners can clash with gesture navigation).
4. Add snippets, or import a CSV.

## Use
Focus any text field. A faint square appears in your chosen corner. Swipe diagonally inward
from it to open the picker. Tap a snippet to insert it. Tap outside or the cross to close.
Password fields are ignored.

## Edge tab and full-screen search
A small tab sits on the screen edge (right by default) while a text field is focused. Swipe it inward
to open a full-screen search with its own keyboard. Type to filter by trigger, name or first sentence;
tap a result and it is inserted at the cursor where you left off. Back or the cross closes it.
Touch and hold the tab or the corner square, then drag, to move it. The gear in the popups opens settings.
In the app you can show the corner square, the edge tab, or both, pick the edge side and size (small, medium, large; medium is the original), and choose
whether the corner swipe opens the compact list or the full-screen search.
If Android's back gesture grabs the tab, touch it nearer the middle of the strip, or switch the edge
side; on gesture navigation the tab asks Android to leave its area alone.

## Typed triggers and numbered choices
Every snippet can have a trigger (the old FastKeys abbreviation). While you type:
- A trigger shared by several snippets (e.g. `zmob`, 8 phone formats) shows a numbered list above
  the keyboard. Type the digit straight after it (`zmob3`) or tap a row.
- A trigger with one snippet expands when you type a space or punctuation after it
  (switch off in the app: "Auto-expand on space").
- Triggers match whole words, case-insensitively, so `afaik` inside another word is left alone.
- To make your own set of choices, give several snippets the same trigger.
Typing events are read locally by the accessibility service and never leave the phone.

## CSV format
```
abbreviation,expansion,group,trigger,auto,sensitive,apps
Sign-off,"Kind regards,
Martin",Email,zsig,,,
Home address,"1 Example Street, Southport",Personal,zaddr,,1,
```
`abbreviation` is the display name. Only the first two columns are required. `auto` (1) expands as you type the
trigger; `sensitive` (1) locks that snippet behind the PIN; `apps` limits it to the listed app package names. Multi-line text must be in quotes. Import merges by abbreviation.

## Fill-in forms and pickers
`[Label]` placeholders in a snippet open a small form before inserting. A field labelled Date or Time opens
the Android date or time picker.

## Export for FastKeys
"Export for FastKeys" saves one zip containing an Excel file per group (no header row; columns trigger, text, name).
In FastKeys use Import > Microsoft Excel > New Tab for each file; the tab takes the group's name. Fill-in fields go back
to FastKeys input boxes, and alternatives return to one snippet. Locked snippets are left out unless you enter your PIN.
App-only features do not carry over: tokens such as `{date}`, auto-expand and app limits.

## Trigger display
Triggers that start with their group name (contact-phone in Contact) show without it (phone) in the lists and search,
to save space. Typing still uses the full trigger. Switch it off under Typing.

## Apps to skip
Under "Apps to skip", tick any apps (a banking app, say) where FastKeys Android should do nothing: no tab, no square,
no suggestions, and nothing you type is read. "Skip the app I was just in" adds the last app you used, and
"Skip games" skips every app Android lists as a game.

## Haptic feedback
A short buzz when the picker or app opens, and when you pick up and drop the edge tab or corner square. Switch it off under Typing.

## Tokens
Put these in snippet text; they are filled in when the snippet is inserted:
`{date}` (dd/MM/yyyy), `{date+7}` / `{date-1}` (days from today), `{day}` (weekday name), `{time}` (HH:mm),
`{datetime}`, `{clipboard}` (Android may block background clipboard reads, in which case it is empty) and
`{cursor}` (where the caret lands afterwards). `[Label]` fill-in fields still work alongside them.

## Groups and sub-groups
Use `/` in a group name for sub-groups, e.g. `Email/Work`. The picker shows top-level groups, and choosing one
reveals its sub-groups. (FastKeys's own Menus block holds launchers and commands, so it is not imported.)

## App-specific snippets
In the snippet editor, "Only in these apps" takes package names (comma-separated). The snippet then appears only
while that app is in front. "Use the app I was just in" fills the box for you. Blank means every app.
FastKeys snippets come in for every app; limit a snippet to an app by adding a phone-side one instead.

## Favourites and most used
Touch and hold a snippet in the picker or search to pin it (shown with a star). Pinned snippets come first,
then the most used.

## Save selected text as a snippet
Select text in a field, open the picker, and tap the plus. The snippet editor opens with the text filled in.

## Word suggestions
Off by default. Turn it on under Typing, and optionally choose a word list (a `.txt` file, one word per line, most
common first). Suggestions also come from words in your unlocked snippets; locked snippets are never used.
Tap a suggestion to complete the word. Nothing is learned from what you type.

## Backup and restore
"Back up settings" saves a JSON file with your phone-added snippets, settings, pins and use counts. It leaves out
the PIN and file locations. "Restore settings" loads one.

## Locked snippets (PIN)
Set a 4-digit PIN in the app. Settings > "Choose what is locked" takes:
- **Trigger prefixes**, e.g. `secret-, bank-` (nothing is locked by default): any snippet whose trigger starts with one is locked.
- **Groups**, e.g. `Banking, Private`: every snippet in those groups is locked.
- A **Locked** tick on any single snippet.

Locked snippets show as "Locked, PIN needed" and are not searchable until you enter the PIN. One entry unlocks
everything for 15 minutes ("Lock now" re-locks early). Five wrong tries give a 30-second lockout. The PIN is stored
as a salted SHA-256 hash. This keeps casual eyes off; it is not encryption of the snippet file.

## FastKeys (Windows) as the source
Choose your FastKeys settings file (`.fdb`) once under "FastKeys file". Keep it in a folder synced to the phone
(Drive, Syncthing, etc.). The app checks the file's modified time about every 30 seconds and re-reads it only when
it has changed, otherwise it uses a cached copy. If the file is unreadable, the last good copy stays in use.
Only the Snippets block is read, and only plain "Send" entries. Phrase-file links and macros are skipped.
Snippets from FastKeys are read-only on the phone; edit them in FastKeys. A phone-added snippet with the same
trigger as a FastKeys one is hidden in favour of the FastKeys version. FastKeys alternatives (lines starting `/`)
become separate numbered choices, and `%INPUT_%` / `%SELECT_%` fields become `[Label]` placeholders.
`tools/convert_fastkeys.py` does the same conversion offline into a CSV.

## Sync
"Sync folder" mirrors `snippets.csv` (phone-added snippets) into any folder (Syncthing, Google Drive, Dropbox).
Newer file wins when the app or picker loads; every save writes the file back.

## Known limits
- Fields that block ACTION_SET_TEXT fall back to clipboard paste.
- Typed triggers use accessibility text events; a few apps (some games, terminals, custom editors)
  do not report text and will not expand.
- Replacing text resets rich-text styling inside the field being edited.
- Digit picks only work for a trigger with 2 to 9 variants; more than 9 are tap-only.
