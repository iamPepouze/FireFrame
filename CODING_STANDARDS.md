# Coding standards

Read during review. Each rule is a judgement call that shellcheck and the tests don't catch; anything a tool
can check belongs in `check.sh` instead.

## Java (`app/src`)

- **Know which thread a callback runs on before handing work to another thread.** `Service.dump`,
  `onAccessibilityEvent`, a receiver's `onReceive` and view callbacks all run on the main thread already.
  Posting to the main looper from there and waiting for it deadlocks until the wait times out. Check the
  Android source or docs for the callback; a guess reads plausibly in review and only fails on the TV.

## Shell (`fireframe.sh`, `test-device.sh`, `scripts/*.sh`)

- **`set -e` is off inside a function called from a condition.** In `a && f`, `a || f`, `if f`, `while f`
  and `! f`, a failing command inside `f` doesn't stop the script. That includes every function `f` calls.
  A function that can be called this way must return its failures explicitly (`|| return 1`), or the
  caller must call it outside the condition. This matters most when a separate `sh script ...` call
  becomes a function call: the separate process had its own `set -e`.
- **Variables set in a subshell are lost.** `$(...)`, every stage of a pipeline (`... | while read`) and
  `( ... )` run in a subshell. A cache or counter must be filled in the calling shell, before the pipeline
  (see `debloat_snapshot` in `scripts/debloat.sh`). A test that counts calls catches this.
- **Sourced files share the caller's variables.** Every variable a function in `scripts/*.sh` sets is
  global in the script that sourced it. Prefix the names in a sourced file (`fo_`, `db_`), and check that a
  new variable doesn't clash with one in `fireframe.sh` or `test-device.sh`.
- **Output text is behaviour.** Users and the README quote the scripts' lines ("would turn off", "Fire OS
  refused", `--list`). A refactor keeps them byte for byte, unless the change is about that text.
