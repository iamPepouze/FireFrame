#!/bin/sh
# Checks that a v* tag may become a Release: the tag matches versionName, and versionName and
# versionCode are both higher than at the previous v* tag. The release workflow runs it first;
# run it yourself before pushing a tag:
#   ./release-check.sh v<versionName>      (the tag may not exist yet: HEAD is checked then)
# Needs a JDK and the git history with tags.
set -e
cd "$(dirname "$0")"
TAG=$1
[ -n "$TAG" ] || { echo "usage: ./release-check.sh <tag>" >&2; exit 1; }
REF=$TAG; git rev-parse -q --verify "refs/tags/$TAG" >/dev/null || REF=HEAD

attr() { git show "$1:app/AndroidManifest.xml" | sed -n "s/.*android:$2=\"\([^\"]*\)\".*/\1/p" | head -1; }

NAME=$(attr "$REF" versionName); CODE=$(attr "$REF" versionCode)
# The highest v* tag on an earlier commit in this commit's history (all parents of a merge),
# not counting tags on this commit itself.
PREV=$(git tag --merged "$REF" --no-contains "$REF" --list 'v*' --sort=-v:refname | head -1)

rm -rf out/release-check; mkdir -p out/release-check
S=app/src/com/fireframe/home
javac -encoding UTF-8 -d out/release-check $S/Version.java $S/ReleaseCheck.java
if [ -n "$PREV" ]; then
  java -cp out/release-check com.fireframe.home.ReleaseCheck "$TAG" "$NAME" "$CODE" "$PREV" "$(attr "$PREV" versionName)" "$(attr "$PREV" versionCode)"
else
  java -cp out/release-check com.fireframe.home.ReleaseCheck "$TAG" "$NAME" "$CODE"
fi
# In the release workflow, the previous tag is where the generated notes start.
[ -z "$GITHUB_OUTPUT" ] || echo "previous=$PREV" >> "$GITHUB_OUTPUT"
echo "$TAG: versionName $NAME, versionCode $CODE${PREV:+, previous $PREV}: OK"
