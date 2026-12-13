#!/bin/sh
# Checks test-device.sh's helpers with no TV: tv and sleep answer from canned text and log every call to a
# file, since most tv calls run in $(...) subshells.
cd "$(dirname "$0")/.." || exit 1
TEST_DEVICE_LIB=1
# shellcheck source=test-device.sh
. ./test-device.sh # only its functions: TEST_DEVICE_LIB stops it before the run

T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
FAILS=0
eq() { # eq <name> <expected> <actual>
  if [ "$2" = "$3" ]; then echo "PASS  $1"
  else printf 'FAIL  %s\n  expected: %s\n  actual:   %s\n' "$1" "$2" "$3"; FAILS=$((FAILS + 1)); fi
}
calls() { grep -c -F -e "$1" "$T/log"; } # calls <text>: how many logged calls contain it
reset() { : > "$T/log"; : > "$T/polls"; }

# The fake TV. FRONT_AFTER: the focus poll from which FireFrame is in front (0: never).
FRONT_AFTER=1
tv() {
  echo "tv $*" >> "$T/log"
  case "$*" in
    "dumpsys window | grep mCurrentFocus")
      echo x >> "$T/polls"; p=$(wc -l < "$T/polls")
      if [ "$FRONT_AFTER" -ne 0 ] && [ "$p" -ge "$FRONT_AFTER" ]; then
        echo "  mCurrentFocus=Window{1 u0 com.fireframe.home/com.fireframe.home.MainActivity}"
      else
        echo "  mCurrentFocus=Window{1 u0 com.amazon.tv.launcher/.ui.HomeActivity}"
      fi ;;
    "wm size") printf 'Physical size: 3840x2160\nOverride size: 1920x1080\n' ;;
    "logcat -d -b crash"*) printf '%s' "$CRASH_LOG" ;;
    *"uiautomator dump"*) echo "$DUMP" ;;
  esac
}
sleep() { echo "sleep $1" >> "$T/log"; }
ROWS_DUMP='<node text="Dock size" content-desc="" /><node text="Glass" content-desc="Labels" />'
DUMP=$ROWS_DUMP
# The Night mode page over the Settings page, as a 1920x1080 TV dumps it: each page's title at the title spot.
PAGES='<hierarchy><node text="11:06" content-desc="" bounds="[140,60][299,140]" />'\
'<node text="Night mode" content-desc="" bounds="[140,64][407,122]" /><node text="Night mode" content-desc="" bounds="[140,214][333,250]" />'\
'<node text="Settings" content-desc="" bounds="[140,64][331,122]" /><node text="Night mode" content-desc="" bounds="[140,766][340,802]" /></hierarchy>'
HOME_DUMP='<hierarchy><node text="11:06" content-desc="" bounds="[140,60][299,140]" /><node text="Netflix" content-desc="" bounds="[785,825][885,864]" /></hierarchy>'
nl='
'

eq "duration under a minute" "45s" "$(duration 45)"
eq "duration of no time" "0s" "$(duration 0)"
eq "duration of a minute" "1m 0s" "$(duration 60)"
eq "duration in minutes" "1m 58s" "$(duration 118)"

reset; keys KEYCODE_DPAD_DOWN 3
eq "a D-pad run is one shell call, 0.5 s between keys, 0.7 s after" \
  "tv input keyevent KEYCODE_DPAD_DOWN; sleep 0.5; input keyevent KEYCODE_DPAD_DOWN; sleep 0.5; input keyevent KEYCODE_DPAD_DOWN${nl}sleep 0.7" \
  "$(cat "$T/log")"
reset; keys KEYCODE_DPAD_CENTER 2
eq "OK is never batched: one guarded key at a time" "2" "$(calls "tv input keyevent KEYCODE_DPAD_CENTER")"
eq "every OK of a run is guarded" "2" "$(calls "mCurrentFocus")"

reset; SIZE=; tap 960 540; tap 1742 94
eq "the screen size is read once per run" "1" "$(calls "tv wm size")"
eq "taps scale to the override size" "1" "$(calls "tv input tap 1742 94")"

reset; FRONT_AFTER=3; home
eq "Home waits only until FireFrame has the focus" "3" "$(calls "mCurrentFocus")"
eq "then 1 s for the home screen to draw" "sleep 1" "$(tail -1 "$T/log")"
reset; FRONT_AFTER=0; home
eq "Home gives up after 8 s of 0.5 s polls" "16" "$(calls "sleep 0.5")"
eq "and still waits the 1 s" "sleep 1" "$(tail -1 "$T/log")"

remote_back() { echo "remote back" >> "$T/log"; }
reset; FRONT_AFTER=2; back_to_fireframe
eq "Back from the remote waits only until FireFrame has the focus" "1 2" \
  "$(calls "remote back") $(calls "mCurrentFocus")"
reset; FRONT_AFTER=0
eq "Back from the remote gives up after 8 s of 0.5 s polls" "1 16" \
  "$(back_to_fireframe >/dev/null; echo $?) $(calls "sleep 0.5")"
FRONT_AFTER=1

reset; read_screen
assert_seen "Dock size|Dock-Größe" >/dev/null; r1=$?
assert_seen "Labels|Beschriftung" >/dev/null; r2=$?
assert_seen "Night mode|Nachtmodus" >/dev/null; r3=$?
assert_absent "Move|Verschieben" >/dev/null; r4=$?
eq "rows on one screen come from one dump" "1" "$(calls "uiautomator dump")"
eq "text and content-desc rows are found, missing ones are not" "0 0 1 0" "$r1 $r2 $r3 $r4"
eq "a missing row prints what it looked for" "    not on screen: Night mode|Nachtmodus" "$(assert_seen "Night mode|Nachtmodus")"

SIZE="1920 1080"; DUMP=$PAGES; read_screen
assert_title "Night mode|Nachtmodus" >/dev/null; r1=$?
assert_title "Dock and apps|Dock und Apps" >/dev/null; r2=$?
eq "a page title is read at the title spot, not from a row" "0 1" "$r1 $r2"
eq "the titles of every open page are read" "Night mode${nl}Settings" "$TITLES"
eq "a missing title prints what it looked for" "    no page title: Dock and apps|Dock und Apps" "$(assert_title "Dock and apps|Dock und Apps")"
SIZE="3840 2160"; DUMP='<node text="Settings" content-desc="" bounds="[280,128][662,244]" />'; read_screen
eq "the title spot scales to the TV's screen size" "Settings" "$TITLES"
SIZE="1920 1080"
reset; DUMP=$HOME_DUMP; back_home 2; r=$?
eq "Back home presses Back once per open page" "2" "$(calls "input keyevent KEYCODE_BACK")"
eq "with no page left open, Back returned home" "0" "$r"
DUMP=$PAGES
eq "a page left open fails Back home and names it" "    page still open: Night mode, Settings${nl}1" "$(back_home 2; echo $?)"
DUMP=$ROWS_DUMP

GEAR='<hierarchy><node text="FireFrame settings" content-desc="" bounds="[1500,150][1880,200]" /></hierarchy>'
reset; DUMP=$GEAR; tap_open 1742 94 "FireFrame settings|FireFrame-Einstellungen"; r=$?
eq "a menu that opens on the first tap: one tap, one screen read" "0 1 1" \
  "$r $(calls "input tap") $(calls "uiautomator dump")"
assert_seen "FireFrame settings" >/dev/null; r=$?
eq "and the caller checks it on that read" "0 1" "$r $(calls "uiautomator dump")"
reset; DUMP=$HOME_DUMP; tap_open 1742 94 "FireFrame settings|FireFrame-Einstellungen"; r=$?
eq "a menu that doesn't open: two taps, one read after each, and it fails" "1 2 2" \
  "$r $(calls "input tap") $(calls "uiautomator dump")"
reset; DUMP=$GEAR; open_settings
eq "the gear menu is read once per open, then OK" "1 1" \
  "$(calls "uiautomator dump") $(calls "input keyevent KEYCODE_DPAD_CENTER")"
reset; DUMP=$HOME_DUMP; open_settings >/dev/null; r=$?
eq "with no gear menu, no OK" "1 0" "$r $(calls "input keyevent KEYCODE_DPAD_CENTER")"

downs() { grep -o KEYCODE_DPAD_DOWN "$T/log" | wc -l | tr -d ' '; }
ups() { grep -o KEYCODE_DPAD_UP "$T/log" | wc -l | tr -d ' '; }
reset; ROW=0; focus_row 6; focus_row 7; focus_row 3; focus_row 3
eq "a Settings row is reached from the row in focus" "7 4 3" "$(downs) $(ups) $ROW"

# The Settings page alone, as Back from a sub page leaves it.
SETTINGS='<hierarchy><node text="11:06" content-desc="" bounds="[140,60][299,140]" />'\
'<node text="Settings" content-desc="" bounds="[140,64][331,122]" /><node text="Night mode" content-desc="" bounds="[140,766][340,802]" /></hierarchy>'
reset; DUMP=$SETTINGS; back_to_settings; r=$?
eq "Back from a sub page presses Back once and lands on the Settings page" "1 0" \
  "$(calls "input keyevent KEYCODE_BACK") $r"
DUMP=$PAGES
eq "a sub page left open fails it and names the pages" "    pages open: Night mode, Settings${nl}1" \
  "$(back_to_settings; echo $?)"
DUMP=$HOME_DUMP
eq "landing home fails it" "    no page title: Settings|Einstellungen${nl}1" "$(back_to_settings; echo $?)"

reset; DUMP=$PAGES; ON_SETTINGS=1; ROW=0; sub_page_round_trip 6 "Night mode|Nachtmodus" >/dev/null
eq "a sub page opens from its row on the Settings page" "6 1 6" \
  "$(downs) $(calls "input keyevent KEYCODE_DPAD_CENTER") $ROW"
reset; ON_SETTINGS=0
eq "with the Settings page not open, a sub page check fails at once" "    Settings page not open${nl}1" \
  "$(sub_page_round_trip 6 "Night mode|Nachtmodus"; echo $?)"
dock_round_trip >/dev/null; r=$?
settings_back_home >/dev/null; r2=$?
eq "and so do the others, with no key sent" "1 1 0" "$r $r2 $(calls "input keyevent")"

reset; N=0; F=0; ON_SETTINGS=1; ROW=6; DUMP="$GEAR$SETTINGS"
eq "a failed sub page check is counted" "FAIL  night mode" "$(settings_check "night mode" false | head -1)"
reset; settings_check "night mode" false >/dev/null
eq "then Home, and the Settings page opens again from its first row" "1 1 1 0" \
  "$F $(calls "input keyevent KEYCODE_HOME") $ON_SETTINGS $ROW"
reset; DUMP=$HOME_DUMP; settings_check "night mode" false >/dev/null
eq "a Settings page that doesn't open again is not open" "0" "$ON_SETTINGS"
N=0; F=0

reset; DUMP='<node text="Quick menu" /><node text="Off" />'"$HOME_DUMP"; ON_SETTINGS=1; ROW=7; HUD_WAS=
settings_back_home; r=$?
eq "Quick menu's value is read on row 11, then one Back returns home" "Off 3 1 0 0" \
  "$HUD_WAS $(downs) $(calls "input keyevent KEYCODE_BACK") $r $ON_SETTINGS"
DUMP=$ROWS_DUMP

SIZE="1920 1080"; DUMP='<node text="Dynamic dock" /><node text="Off" /><node text="Nach unten öffnet alle Apps" /><node text="An" />'\
'<node text="Labels" /><node text="Always" />'; read_screen
eq "a row's value is the text after its title, in either language" "An" "$(row_value "Down opens all apps|Nach unten öffnet alle Apps")"
eq "a row not on screen has no value" "" "$(row_value "Quick menu|Schnellmenü")"
DUMP=$ROWS_DUMP

reset; CRASH_SINCE='11-28 15:38:39.000'; CRASH_LOG=''; no_crash; r=$?
eq "the crash check reads only what was logged since the run started" \
  "tv logcat -d -b crash -T '11-28 15:38:39.000' 2>/dev/null" "$(cat "$T/log")"
eq "no crash since then passes" "0" "$r"
CRASH_LOG="E AndroidRuntime: Process: com.fireframe.home, PID: 21445"; no_crash >/dev/null; r=$?
eq "a FireFrame crash since then fails" "1" "$r"
reset; CRASH_SINCE=''; CRASH_LOG=''; no_crash
eq "with no start time, the whole buffer is read" "tv logcat -d -b crash 2>/dev/null" "$(cat "$T/log")"

[ "$FAILS" -eq 0 ] || { echo "$FAILS device test checks failed"; exit 1; }
echo "All device test checks passed."
