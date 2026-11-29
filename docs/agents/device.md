# Installing on the test TV

The maintainer's TV runs releases, signed with the fork's key. This clone's `key.jks` is gitignored and
`build.sh` makes a throwaway one when it's missing, so a plain build can't update the TV:
`INSTALL_FAILED_UPDATE_INCOMPATIBLE`.

- Sign with the release key through `.env` (`KEYSTORE`, `KEYSTORE_PASS`; see README, "Forks"). The
  maintainer keeps the key and its password outside the repo: ask where if `.env` is missing. Leave the key
  and password where they are: never copy, print or commit them.
- Run `./build.sh` right before `./fireframe.sh install <tv-ip>`: install reuses any APK already in `out/`.
  `build.sh` prints the certificate; the fork's is `CERT_SHA256` in `.github/workflows/release.yml`.
- On a signature mismatch, fix the signing and keep FireFrame installed: uninstalling erases the TV's
  FireFrame settings.
- The TV's address comes from the maintainer or local agent notes, never from GitHub (`<tv-ip>` there).
- A one-off command on the TV goes through the scripts' own adb lookup, which also finds an adb that isn't on
  the PATH: `sh -c '. scripts/adb.sh; IP=<tv-ip>; adb_setup; tv "<command>"'`.

## When to run test-device.sh

Unit tests (`./test.sh`) carry most of the testing; a device run checks only what a TV alone can show.

- **Once per pull request that changes the APK** (anything under `app/`, or `test-device.sh` itself): after the
  last review fix, right before merge. Not before review as well. Docs, CI, script-only and unit-test-only pull
  requests skip it.
- **Once on the Release draft**, before pressing Publish (ADR 0003): install the CI-signed draft APK, not a local
  build. If it fails, delete the draft, merge a fix and tag a higher versionCode; never move a pushed tag.
- Logic in an Android-only class goes behind a plain-Java seam with unit tests, as `Takeover.java` does. A pull
  request that adds such a test deletes the device checks it replaces, in the same pull request.
- What stays on the device: Home lands on FireFrame and never on the Amazon home screen, the Quick menu over
  Amazon's and its Back, the "Amazon home screen" escape and its Back, memory, crashes, and one "it opens, Back
  returns home" check per screen.
