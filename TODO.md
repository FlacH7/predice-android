# Backlog

Ideas and planned features, in no particular order. Completed items move to
CHANGELOG.md; this file is only for things not yet scheduled.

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
