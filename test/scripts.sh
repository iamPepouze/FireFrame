#!/bin/sh
# Checks the debloat.txt reader and the Fire OS table in scripts/, with no TV: tv answers from canned text.
cd "$(dirname "$0")/.." || exit 1
. ./scripts/adb.sh
. ./scripts/debloat.sh

T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
F=0
eq() { # eq <name> <expected> <actual>
  if [ "$2" = "$3" ]; then echo "PASS  $1"
  else printf 'FAIL  %s\n  expected: %s\n  actual:   %s\n' "$1" "$2" "$3"; F=$((F + 1)); fi
}

cat > "$T/debloat.txt" <<'EOF'
# a comment
  # an indented comment

safe     com.example.ads        # ads service
safe     com.example.off        # already off
safe     com.example.gone       # not on this TV
alexa    com.example.alexa      #   voice, with "quotes"
updates  com.example.ota
EOF
DEBLOAT_TXT=$T/debloat.txt

# The fake TV: every package-list call is counted in a file, since pipelines run in subshells.
: > "$T/calls"
tv() {
  case "$*" in
    "pm list packages -e") echo pm >> "$T/calls"; printf 'package:com.example.ads\npackage:com.example.alexa\npackage:com.example.ota\npackage:com.other\n' ;;
    "pm list packages -d") echo pm >> "$T/calls"; printf 'package:com.example.off\n' ;;
    *) echo "unexpected tv $*" >&2 ;;
  esac
}
nl='
'
debloat_snapshot # in this shell, as fireframe.sh does: the $(...) below are subshells

eq "comments and blank lines skipped, notes without '# '" \
"safe com.example.ads ads service${nl}safe com.example.off already off${nl}safe com.example.gone not on this TV${nl}alexa com.example.alexa voice, with \"quotes\"${nl}updates com.example.ota " \
  "$(debloat_rows)"
eq "every group in the file (--all)" "alexa safe updates" "$(debloat_groups | tr '\n' ' ' | sed 's/ $//')"

# What fireframe.sh debloat passes: " safe " by default, --also adds groups, --all every group.
eq "safe only by default, enabled packages only" "com.example.ads ads service" "$(debloat_plan " safe ")"
eq "--also adds groups" "com.example.ads ads service${nl}com.example.alexa voice, with \"quotes\"" "$(debloat_plan " safe alexa ")"
eq "--all covers every group" "com.example.ads com.example.alexa com.example.ota" \
  "$(debloat_plan " $(debloat_groups | tr '\n' ' ') " | awk '{print $1}' | tr '\n' ' ' | sed 's/ $//')"
eq "setup count: enabled packages only" "1" "$(debloat_count safe)"
eq "setup count: a group with none on" "0" "$(debloat_count nosuchgroup)"
eq "--list: on/off only for packages on the TV" \
  "on   safe         com.example.ads${nl}off  safe         com.example.off${nl}on   alexa        com.example.alexa${nl}on   updates      com.example.ota" \
  "$(debloat_list)"
eq "one package-list call per state, not per package" "2" "$(wc -l < "$T/calls" | tr -d ' ')"
debloat_forget; debloat_snapshot
eq "debloat_forget reads the lists again" "4" "$(wc -l < "$T/calls" | tr -d ' ')"

eq "SDK 25 is Fire OS 6" "Fire OS 6" "$(fireos 25 name)"
eq "SDK 25 uses the log watcher" "logwatcher" "$(fireos 25 home)"
case "$(fireos 25 message)" in "Fire OS 6:"*) r=ok ;; *) r="$(fireos 25 message)" ;; esac
eq "SDK 25 gets the Fire OS 6 message" ok "$r"
eq "SDK 28 is Fire OS 7" "Fire OS 7" "$(fireos 28 name)"
eq "SDK 28 uses the accessibility service" "accessibility" "$(fireos 28 home)"
eq "SDK 30 is Fire OS 8" "Fire OS 8" "$(fireos 30 name)"
eq "SDK 30 uses the accessibility service" "accessibility" "$(fireos 30 home)"
eq "SDK 22 is not Fire OS 6" "" "$(fireos 22 name)"
case "$(fireos 22 message)" in *"not been tested"*) r=ok ;; *) r="$(fireos 22 message)" ;; esac
eq "an unknown SDK is not tested" ok "$r"
eq "unknown below 26: log watcher" "logwatcher" "$(fireos 24 home)"
eq "unknown from 26: accessibility service" "accessibility" "$(fireos 34 home)"

[ "$F" -eq 0 ] || { echo "$F shell checks failed"; exit 1; }
echo "All shell checks passed."
