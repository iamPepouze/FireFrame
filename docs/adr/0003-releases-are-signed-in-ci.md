# Releases are signed in CI

Pushing a `v*` tag makes GitHub Actions build, sign and upload a Release draft. The fork's signing key is stored as a GitHub secret so CI can do this. A leaked key can't be taken back: anyone holding it could sign updates every TV would accept. So the key is kept as narrowly as possible:

- It is a secret of a `release` environment that only `v*` tags may use, not a repo secret. A workflow pushed to a stray branch can't read it.
- The release job uses only `actions/*` steps pinned by commit SHA, plus the `gh` CLI. No third-party actions touch the key.
- The offline backup stays the source of truth. The secret is a copy.

The job also fails unless the signed APK's certificate matches the fork's known SHA-256 (`364f3ed2…c371`). A missing secret already makes signing fail, but a wrong key would sign without complaint, and no TV could install that APK. Left to itself, `build.sh` even makes a new key quietly.

## Considered Options

- **Sign locally, with CI making only the unsigned APK.** The key never leaves the computer, but every Release needs a manual download, sign and upload.
- **Plain repo secret.** Simpler, but any workflow on any branch can read it.
- **Publish straight from the tag.** Rejected: every TV's Update check reads the latest Release, so CI makes a draft that is tried on a TV before it is published.

## Consequences

- If the GitHub account is compromised, the key is compromised: the account needs 2FA.
- Rotating the key means an uninstall on every TV (see ADR 0002), so a suspected leak is costly, not routine.
- A draft that fails on the TV is never published: delete it, merge a fix and push a new tag with a higher versionCode. A pushed tag is never moved, deleted or pushed again.
