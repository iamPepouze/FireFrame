# Upstream syncs land as merge commits

Every other PR to `main` is squash-merged. A PR that brings in upstream (`dyascj/FireFrame`) is the one exception: it is merged with a merge commit, so upstream's commits become ancestors of `main`. If a sync were squashed, git would not know upstream's commits were already in. The next sync would then have to resolve the same conflicts again, against all of upstream's history since the fork point. The fork has rewritten the code upstream changes most (Options, the Settings menu, the Dock, the device test), so those conflicts are large.

GitHub can't allow a merge method for some PRs only. So merge commits stay off. They are turned on, in the `main` ruleset and in the repo settings, only to merge a sync PR, and then turned off again.

## Considered Options

- **Squash syncs like any PR.** Keeps one rule, but each sync starts again from the fork point.
- **Leave merge commits allowed.** Less to do, but nothing stops an ordinary PR from being merged with a merge commit by mistake.
- **Port upstream by hand, never merge.** The fork's history stays linear, but nothing in git shows which upstream version the fork includes.

## Consequences

- `main` has merge commits from upstream syncs only. A sync fits upstream's changes to the fork's code where its branch merges upstream, so that is where its conflicts are resolved.
- A sync PR is checked like any other: green `check`, up to date with `main`.
- Upstream's own version numbers stay in its history. The fork sets its own in the merge (ADR 0002).
