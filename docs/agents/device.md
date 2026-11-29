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
A run takes about 3 m 45 s (25 checks, measured on 2026-11-29); a pull request that cuts device checks measures
again and updates this line.

- **Once per pull request that changes the APK** (anything under `app/`, or `test-device.sh` itself): after the
  last review fix, right before merge, not also before review. Docs, CI, script-only and unit-test-only pull
  requests skip it.
- **Once on the Release draft**, before pressing Publish: the CI-signed draft APK, not a local build. Download
  the draft's APK to `out/fireframe.apk` and run `./fireframe.sh install <tv-ip>` without `./build.sh` (install
  takes the APK already in `out/`). If the run fails, see ADR 0003, "Consequences".
- Logic in an Android-only class goes behind a plain-Java seam with unit tests, as `Takeover.java` does.
- A device check goes in the same pull request as the unit test that replaces it, never before, so coverage
  never dips.
- The target, which the device test is still shrinking towards: Home lands on FireFrame and never on the Amazon
  home screen, the Quick menu over Amazon's and its Back, the "Amazon home screen" escape and its Back, memory,
  crashes, and one "it opens, Back returns home" check per screen. Checks that read a screen row by row (rows,
  labels, hints) go once a unit test covers them; don't add new ones.
