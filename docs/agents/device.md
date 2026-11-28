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
