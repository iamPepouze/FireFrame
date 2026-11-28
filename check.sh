#!/bin/sh
# Everything the CI check job runs on a pull request: shellcheck, the tests and a full build. Run it before
# pushing. CI calls this script, so the two lists can't drift apart.
set -e
cd "$(dirname "$0")"
shellcheck -S warning -x ./*.sh scripts/*.sh test/*.sh
./test.sh
./build.sh
