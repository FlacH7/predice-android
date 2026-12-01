# Backlog

Ideas and planned features, in no particular order. Completed items move to
CHANGELOG.md; this file is only for things not yet scheduled.

## Export/import the model as a real file (Downloads folder)

Today «Exportar modelo» shares the JSON as plain text (ACTION_SEND with
EXTRA_TEXT), which lands in apps that handle text and is awkward: the user
ends up pasting a wall of text somewhere. Export should instead write a
real `predice-modelo.json` file into the user's Downloads folder
(MediaStore.Downloads — no storage permission needed on API 29+, and the
collection is directly visible in any file manager), and «Importar modelo»
should open the system file picker (ACTION_OPEN_DOCUMENT) to read a JSON
file back, keeping the current paste-text dialog as a fallback or as an
extra option. The model stays 100% local: it is just a file the user can
see, copy, or back up by hand.

## Unlearning on edit (context replacement)

When the user deletes a word they just typed and writes a different one in
the same spot, treat it as a context preference signal, not as a typo: the
replacement should be reinforced in that exact n-gram context (and the
removed word weakened there), so next time the model prefers the replacement
in that context. Only applies within a short, immediate window (same cursor
position, right after committing the word) — editing old text must not
untrain anything. This is separate from typo handling (see the dictionary
editor): «I wrote bailw and fixed it» is a typo; «I wrote bailw and changed
my mind to canté» is context preference.

## Greek layout: shift key

Add a ⇧ key to the Greek symbols page (page 4) to toggle between lowercase
and uppercase Greek letters (α ↔ Α …), which frees slots to fit more
characters in that layout.

## Keyboard always reopens on the letters page

Whenever the keyboard is opened (new field, new app, new session) it must
start on the main letters layout — today it can reopen on whatever symbols
page it was left on (e.g. switch to the math page, leave the app, tap a
text field somewhere else and the keyboard comes back on the math page).
The page state (letters / symbols 1-4) resets to letters on every open.

The selected **language**, however, must be remembered: if the keyboard is
set to EN or 中文, reopening keeps that language. Only the layout page
resets; the language stays where the user left it.
