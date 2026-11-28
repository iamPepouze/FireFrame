# shellcheck shell=sh
# The one reader of debloat.txt, sourced by fireframe.sh (after scripts/adb.sh, for tv). Only functions.
# debloat.txt's lines are: group  package  # note. Lines starting with # and blank lines are skipped.
DEBLOAT_TXT=${DEBLOAT_TXT:-debloat.txt}

# debloat_rows ["group group ..."]: one "group package note" line per package, the note without its "# ".
# With groups, only the packages in those groups.
debloat_rows() {
  awk -v want=" $1 " '
    /^[[:space:]]*#/ || NF < 2 { next }
    want != "  " && index(want, " " $1 " ") == 0 { next }
    { note = $0
      sub(/^[[:space:]]*[^[:space:]]+[[:space:]]+[^[:space:]]+[[:space:]]*/, "", note)
      sub(/^#[[:space:]]*/, "", note); sub(/[[:space:]]+$/, "", note)
      print $1, $2, note }' "$DEBLOAT_TXT"
}

# Every group named in debloat.txt, one per line.
debloat_groups() { debloat_rows | awk '{print $1}' | sort -u; }

# Reads the TV's enabled and disabled package lists, once per run (until debloat_forget).
# Call it before a pipeline that uses debloat_state: a pipeline runs in a subshell and can't keep them.
debloat_snapshot() {
  [ -n "$db_read" ] && return 0
  db_on=$(tv pm list packages -e); db_off=$(tv pm list packages -d); db_read=1
}

# After packages were turned off or on, the snapshot is out of date.
debloat_forget() { db_read=""; db_on=""; db_off=""; }

# debloat_state <package>: "off", "on" or "missing", from the snapshot.
debloat_state() {
  case "
$db_off
" in *"
package:$1
"*) echo off; return ;; esac
  case "
$db_on
" in *"
package:$1
"*) echo on; return ;; esac
  echo missing
}

# debloat_plan "group ...": "package note" for each package in those groups that is on right now, each
# package once. Like debloat_count and debloat_list, it uses the snapshot: take it first in the calling shell.
debloat_plan() {
  debloat_snapshot
  debloat_rows "$1" | awk '!seen[$2]++' | while read -r _ pkg note; do
    [ "$(debloat_state "$pkg")" = on ] && echo "$pkg $note"
  done
  return 0
}

# debloat_count <group>: how many of the group's packages are on right now.
debloat_count() { debloat_plan "$1" | wc -l | tr -d ' '; }

# --list: on/off for every package in debloat.txt that this TV has.
debloat_list() {
  debloat_snapshot
  debloat_rows | while read -r group pkg _; do
    case "$(debloat_state "$pkg")" in
      off) state="off" ;;
      on) state="on " ;;
      *) continue ;;
    esac
    printf '%s  %-12s %s\n' "$state" "$group" "$pkg"
  done
}
