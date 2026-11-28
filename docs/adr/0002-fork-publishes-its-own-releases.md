# The fork publishes its own Releases

This fork (`iamPepouze/FireFrame`) publishes its own Releases, signed with its own key, and its Update check follows the fork, not upstream (`dyascj/FireFrame`). Android only lets an app update over an install signed with the same key. Once the code differs from upstream, upstream's signed APK would be a dead end: moving off it means an uninstall, which wipes the Dock, Folders, Hidden apps and Settings. So the fork's first install already uses the fork's key. That first Release changes one thing from upstream 1.2.0: the repo its Update check follows.

A fork version is the upstream version it is built on plus a fork counter: `1.2.0.1`, `1.2.0.2`, and after merging upstream 1.3.0, `1.3.0.1`. This keeps the upstream base readable, and the version still compares as newer than that upstream version.

## Considered Options

- **Install upstream's signed APK.** Nothing to build, but no later fork build could update over it.
- **Keep following upstream's Releases with the fork's key.** The stick would offer upstream Releases that it can't install.
- **Reuse upstream's numbers (1.2.0) or start an unrelated line (2.0.0).** The first hides that the code differs. The second loses which upstream version a Release is built on.

## Consequences

- The signing key lives outside the repo and has a backup. Losing it means every stick needs an uninstall to take a new Release.
- `versionCode` must go up with every Release, as well as the version.
- The stick never sees upstream's Releases. Upstream changes reach it only by being merged into the fork and released again.
