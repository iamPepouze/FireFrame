# Issue tracker: GitHub

Issues and specs for this repo live as GitHub issues. Use the `gh` CLI for all operations.

## Conventions

- **Create an issue**: `gh issue create --repo iamPepouze/FireFrame --title "..." --body "..."`. Use a heredoc for multi-line bodies.
- **Read an issue**: `gh issue view --repo iamPepouze/FireFrame <number> --comments`, filtering comments by `jq` and also fetching labels.
- **List issues**: `gh issue list --repo iamPepouze/FireFrame --state open --json number,title,body,labels,comments --jq '[.[] | {number, title, body, labels: [.labels[].name], comments: [.comments[].body]}]'` with appropriate `--label` and `--state` filters.
- **Comment on an issue**: `gh issue comment --repo iamPepouze/FireFrame <number> --body "..."`
- **Apply / remove labels**: `gh issue edit --repo iamPepouze/FireFrame <number> --add-label "..."` / `--remove-label "..."`
- **Close**: `gh issue close --repo iamPepouze/FireFrame <number> --comment "..."`

**Always target the fork, `iamPepouze/FireFrame`, never upstream (`dyascj/FireFrame`).** This clone has an `upstream` remote, so pass `--repo iamPepouze/FireFrame` on every `gh issue`/`gh pr` call (the default is also pinned via `gh repo set-default`, but don't rely on it). Upstream issues and PRs are out of scope unless the user explicitly asks.

## Merging

PRs are squash-merged (the only method allowed), and GitHub deletes the branch after the merge. The commits of a merged branch are therefore never ancestors of `main`: to know whether a PR landed, ask `gh pr view --repo iamPepouze/FireFrame <n> --json state`, not git. `main` only takes PRs whose `check` job passed while up to date with `main`.

### Upstream syncs: the one exception

A PR that brings in upstream (`dyascj/FireFrame`) is merged with a merge commit, not squashed, so upstream's commits become ancestors of `main` and the next sync doesn't resolve the same conflicts again (ADR 0004). GitHub can't allow a merge method for some PRs only, so merge commits stay off and are turned on just for the sync:

1. **Turn on.** Add "Merge" to the allowed merge methods of the `main: PRs with a green Check` ruleset, and tick "Allow merge commits" in the repo settings (General → Pull Requests).
2. **Merge.** `gh pr merge --repo iamPepouze/FireFrame <n> --merge`. The sync PR is checked like any other first: green `check`, up to date with `main`.
3. **Turn off.** Untick "Allow merge commits" and take "Merge" out of the ruleset again, right after the merge, so squash is once more the only method.

Nothing else changes: every other PR is still squash-merged. For a sync PR, git does show upstream's commits as ancestors of `main`.

## Pull requests as a triage surface

**PRs as a request surface: no.** _(Set to `yes` if this repo treats external PRs as feature requests; `/triage` reads this flag.)_

When set to `yes`, PRs run through the same labels and states as issues, using the `gh pr` equivalents:

- **Read a PR**: `gh pr view --repo iamPepouze/FireFrame <number> --comments` and `gh pr diff --repo iamPepouze/FireFrame <number>` for the diff.
- **List external PRs for triage**: `gh pr list --repo iamPepouze/FireFrame --state open --json number,title,body,labels,author,authorAssociation,comments` then keep only `authorAssociation` of `CONTRIBUTOR`, `FIRST_TIME_CONTRIBUTOR`, or `NONE` (drop `OWNER`/`MEMBER`/`COLLABORATOR`).
- **Comment / label / close**: `gh pr comment --repo iamPepouze/FireFrame`, `gh pr edit --repo iamPepouze/FireFrame --add-label`/`--remove-label`, `gh pr close --repo iamPepouze/FireFrame`.

GitHub shares one number space across issues and PRs, so a bare `#42` may be either: resolve with `gh pr view --repo iamPepouze/FireFrame 42` and fall back to `gh issue view --repo iamPepouze/FireFrame 42`.

## When a skill says "publish to the issue tracker"

Create a GitHub issue.

Besides the triage label (`ready-for-agent` etc.), also add a type label: `bug` when it fixes wrong behaviour, `enhancement` when it adds or reshapes something, or both when it does both. This applies to issues from `/to-spec` and `/to-tickets` too.

## When a skill says "fetch the relevant ticket"

Run `gh issue view --repo iamPepouze/FireFrame <number> --comments`.

## Wayfinding operations

Used by `/wayfinder`. The **map** is a single issue with **child** issues as tickets.

- **Map**: a single issue labelled `wayfinder:map`, holding the Notes / Decisions-so-far / Fog body. `gh issue create --repo iamPepouze/FireFrame --label wayfinder:map`.
- **Child ticket**: an issue linked to the map as a GitHub sub-issue (`gh api` on the sub-issues endpoint). Where sub-issues aren't enabled, add the child to a task list in the map body and put `Part of #<map>` at the top of the child body. Labels: `wayfinder:<type>` (`research`/`prototype`/`grilling`/`task`). Once claimed, the ticket is assigned to the driving dev.
- **Blocking**: GitHub's **native issue dependencies**, the canonical, UI-visible representation. Add an edge with `gh api --method POST repos/iamPepouze/FireFrame/issues/<child>/dependencies/blocked_by -F issue_id=<blocker-db-id>`, where `<blocker-db-id>` is the blocker's numeric **database id** (`gh api repos/iamPepouze/FireFrame/issues/<n> --jq .id`, _not_ the `#number` or `node_id`). GitHub reports `issue_dependencies_summary.blocked_by` (open blockers only, the live gate). Where dependencies aren't available, fall back to a `Blocked by: #<n>, #<n>` line at the top of the child body. A ticket is unblocked when every blocker is closed.
- **Frontier query**: list the map's open children (`gh issue list --repo iamPepouze/FireFrame --state open`, scoped to the map's sub-issues / task list), drop any with an open blocker (`issue_dependencies_summary.blocked_by > 0`, or an open issue in the `Blocked by` line) or an assignee; first in map order wins.
- **Claim**: `gh issue edit --repo iamPepouze/FireFrame <n> --add-assignee @me`, the session's first write.
- **Resolve**: `gh issue comment --repo iamPepouze/FireFrame <n> --body "<answer>"`, then `gh issue close --repo iamPepouze/FireFrame <n>`, then append a context pointer (gist + link) to the map's Decisions-so-far.
