# Release runbook

How predice_ ships builds. `CONTRIBUTING.md` states the policy; this
file is the step-by-step memory so the process is never improvised.

## The golden rule

One merged PR = one release. CI only fires on pushes to `main`;
branch pushes build nothing. A cycle is never split across two merges.

## Cycle checklist

1. Cut a branch from `main`: `feature/<name>`, `fix/<name>` or
   `docs/<name>`.
2. Commit everything for the cycle there — code, the base
   `versionName` bump in `app/build.gradle` (once per cycle, only when
   user-facing behavior changes), and the `CHANGELOG.md` entry
   (left undated until the release is confirmed working).
3. Open a PR against `main` describing what changed and what to test.
4. **If the cycle needs a step only the owner can do** — anything under
   `.github/workflows/` (the assistant's token lacks the `workflow`
   scope), repo settings, secrets — then:
   - the PR stays **OPEN**;
   - the PR description carries the exact file contents to apply;
   - the owner applies them **on the PR branch** (open the file from
     the branch page in the web editor and choose "Commit directly to
     the `<branch>` branch"), reviews, and squash-merges;
   - never merge the assistant's part first and the manual part after
     — that would produce two releases for one cycle.
5. If there is no manual step, the PR is squash-merged right away.
6. CI publishes exactly one release (see below). Install it — from the
   in-app banner, or with adb — and only then date the CHANGELOG entry.

## What CI produces on each push to `main`

Defined in `.github/workflows/build-apk.yml`:

- `versionCode` = GitHub Actions run number
- `versionName` = `<base from app/build.gradle>.<run number>`
  (e.g. `1.1.0.21`)
- release tag: `v<run number>`
- release title: `predice_ <versionName>`
- asset: `predice_v<versionName>.apk`, zipaligned and signed with the
  release keystore

The versioned asset name is deliberate: unique file names stop browsers
from serving a stale cached APK. The in-app updater (`UpdateChecker`)
matches the release asset by its `.apk` extension, never by a fixed
name, so assets may be renamed freely without touching the app.

## Docs-only changes (TODO.md, README, CHANGELOG dating…)

The build workflow ignores pushes where **every** changed file matches
`paths-ignore: '**.md'`, so a docs-only merge produces no release and
no version bump. If a push mixes docs and code, it builds normally —
which is exactly what we want.

Belt and braces: docs-only squash merges also carry `[skip ci]` in the
merge title. It is the deliberate, visible "no release" signal, and it
protects the day someone edits the workflow and forgets the path
filter. **Never** put `[skip ci]` on a PR that touches code — that push
would land on `main` with no build at all.

## Verifying an installed build

```sh
adb install -r predice_v<versionName>.apk   # or update via the in-app banner
adb shell dumpsys package com.predice.ime | grep -i version
# expected: versionCode=<run number>  versionName=<base>.<run number>
```

## Secrets

Values live in the repo's GitHub Secrets, never in files:

- `KEYSTORE_BASE64` — the release keystore, base64-encoded
- `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`

The keystore itself is backed up outside the repository. Never commit
the `.jks` file or its passwords.

## Troubleshooting

- **Stray/duplicate releases** (e.g. from accidental direct pushes to
  `main`): keep the newest, delete the rest from the Releases page.
  The updater always reads `releases/latest`, so the newest wins.
- **Update banner not appearing**: the checker runs once per calendar
  day. Use the panel's "Buscar actualizaciones" button to force it.
- **Pushing a workflow file is rejected**: expected — workflow files
  require the `workflow` OAuth scope. Apply them from the GitHub web
  editor on the PR branch instead (checklist step 4).
- **A build publishes with the old asset name**: the workflow change
  has not landed on `main` yet; check that the YAML in
  `.github/workflows/build-apk.yml` matches the runbook in the repo.
