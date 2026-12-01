# Development & release policy

predice_ is a one-person project developed together with an AI assistant.
This file fixes the process both sides follow so that **one change cycle
produces exactly one release**. The step-by-step runbook lives in
`RELEASING.md`.

## The golden rule

**NEVER commit or push directly to `main`. No exceptions. Not for a
one-line fix, not for a typo, not "just this once".** Every single
change — code, docs, config, deletions — follows the same path:

**create a branch → open a pull request → squash-merge it.**

`main` is protected by this policy, not by GitHub settings: the only
thing standing between `main` and a broken release is our discipline.
The AI assistant must follow this rule too, exactly like a human
contributor, and must refuse or undo any accidental direct commit by
cleaning it up through a branch + PR.

## Branching

- Every change — feature, fix, docs — lives on a short-lived branch cut
  from `main`:
  - `feature/<name>` for user-facing features
  - `fix/<name>` for bug fixes
  - `docs/<name>` for documentation-only changes
- A cycle may contain any number of commits on its branch.

## Pull requests

- When the cycle is complete, a pull request is opened against `main`
  describing what changed and what to test.
- PRs are **squash-merged**, so `main` receives one clean commit per cycle.
- **If the cycle includes a step only the owner can do** (workflow
  files, repo settings, secrets), the PR stays **OPEN**: the owner
  commits that part to the same PR branch and then merges. One cycle,
  one merge, one release — never two half-releases.

## Releases

- CI (`.github/workflows/build-apk.yml`) builds, signs and publishes a
  release on **every push to `main`**. Branch pushes build nothing.
- Merging a PR is a single push to `main`, so each merged PR produces
  **exactly one release** — no matter how many commits the branch had.
  (This is also why direct commits to `main` are forbidden: each one
  fires a full release build.)
- Release naming:
  - tag: `v<ci-run-number>` (e.g. `v19`)
  - title: `predice_ <version>`
  - asset: `predice_v<version>.apk`
  - where `<version>` is the base `versionName` from `app/build.gradle`
    plus the CI run number (e.g. `1.1.0.19`). The unique asset name also
    prevents stale-download caching.

## Versioning & changelog

- The base version in `app/build.gradle` is bumped **in the same branch**
  that introduces the user-facing changes, one bump per cycle.
- `CHANGELOG.md` gets one section per cycle, added in the same branch and
  dated once the release is installed and confirmed working.
- The in-app updater (`UpdateChecker`) locates the APK by its `.apk`
  extension, not by a fixed file name, so release assets may be renamed
  freely.

## House rules (unchanged)

- 100% local: the only internet use is checking for and downloading
  updates. Nothing typed ever leaves the phone.
- No system notifications, ever.
- Password fields are never recorded.
- The keyboard never auto-corrects.
- UI text is in Spanish; repository documentation is in English.
