#!/bin/sh
# Runs the checks in test/ on the parts of FireFrame that are plain Java (no Android needed, just a JDK).
set -e
cd "$(dirname "$0")"
rm -rf out/test; mkdir -p out/test
# Every source file with no Android import is plain Java and is compiled here, so a new plain-Java module can't be
# left out of the tests. One that reaches Android without an import fails to compile here: import it instead.
PLAIN=$(grep -L '^import android\.' app/src/com/fireframe/home/*.java)
# shellcheck disable=SC2086 # one argument per file, on purpose (no spaces in the names)
javac -encoding UTF-8 -d out/test $PLAIN test/com/fireframe/home/*.java
java -cp out/test com.fireframe.home.Tests
sh test/scripts.sh
sh test/device.sh
