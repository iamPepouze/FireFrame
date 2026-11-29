## Workflow

- `main` only takes squash-merged PRs: branch before committing (`docs/agents/issue-tracker.md#merging`).
- Commit before `/code-review`: it reviews committed changes only.
- `./check.sh` runs what CI's check job runs. Reviews read `CODING_STANDARDS.md`.
- Installing a build on the TV, or a signature mismatch: `docs/agents/device.md`.
- `./test-device.sh` runs once per APK-changing PR (after the last fix) and on the Release draft: `docs/agents/device.md#when-to-run-test-devicesh`.

## Agent skills

### Issue tracker

GitHub Issues on the fork `iamPepouze/FireFrame` (never upstream `dyascj/FireFrame`). See `docs/agents/issue-tracker.md`.

### Triage labels

Default vocabulary: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: one `CONTEXT.md` + `docs/adr/` at the repo root. See `docs/agents/domain.md`.
