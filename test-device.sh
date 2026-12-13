#!/bin/sh
# FireFrame device test: checks the main features on a real Fire TV over adb.
#
#   ./test-device.sh [-v] <tv-ip>
#
# Prints PASS / FAIL per check and exits 1 if any check failed. WARN is not counted: the move-mode hint (see
# below) and known failures that have an open issue (see known), so a FAIL always means something new.
# -v prints the screen text when a text check fails, to debug.
# It changes nothing permanent: no installs, no settings, no data cleared, no sleep.
# It only presses keys, taps, opens menus and reads the screen. Every test ends on FireFrame's home screen.
# Not "set -e": a failed check must not stop the others.
# Safety: OK, ENTER, long press and taps are sent only while FireFrame is in front, else the run aborts (Home, exit 2).
# Safety: navigation keys (D-pad, Back, Home) are always allowed; they are how the script gets out. One Back comes
# from a virtual remote (remote_back), which is gone again once the key is sent.
# Safety: at most 80 OK/ENTER/long press/tap per run, then the run aborts.
# Safety: Amazon's quick menu (HUD) does not count as FireFrame.
set -f # the texts below contain "|" and must never be globbed

PKG=com.fireframe.home
XML=/sdcard/ff-test.xml # temp file for uiautomator, removed after each read
N=0 F=0 SENT=0 FOCUS= # checks run, checks failed, OK/ENTER/taps sent, last focus line
SCREEN='' TITLES='' SIZE='' # the last screen read and its page titles (read_screen), the TV's screen size (screen_size)
CRASH_SINCE='' # the TV's clock when the run started, as logcat -T takes it: crashes before it don't count

# True if FireFrame is in front. FOCUS keeps the focus line for messages.
in_front() {
  FOCUS=$(tv "dumpsys window | grep mCurrentFocus")
  case "$FOCUS" in *com.amazon.tv.settings.v2/*HudActivity*) return 1 ;; esac
  case "$FOCUS" in *"$PKG"*) return 0 ;; esac
  return 1
}

# Stop the run: Home, summary line, exit 2.
abort() {
  echo "ABORT: $1"
  home
  echo "$N checks, $F failed, aborted, $(duration $(($(date +%s) - START)))"
  exit 2
}

# Every OK, ENTER, long press and tap goes through here first.
guard_select() {
  SENT=$((SENT + 1))
  [ "$SENT" -le 80 ] || abort "more than 80 OK/ENTER/taps in one run, last was $1"
  in_front || abort "$1: FireFrame is not in front (focus: $FOCUS)"
}

# Press a remote key, then let the screen react. OK-type keys are guarded: they would click what is in front.
key() {
  case "$1" in KEYCODE_DPAD_CENTER|KEYCODE_ENTER|KEYCODE_NUMPAD_ENTER) guard_select "$1" ;; esac
  tv "input keyevent $1"; sleep 0.7
}

# Press D-pad key $1 $2 times in one shell call, 0.5 s apart, then let the screen react. Any other key is
# sent one at a time through key, so OK stays guarded.
keys() {
  case "$1" in
    KEYCODE_DPAD_UP|KEYCODE_DPAD_DOWN|KEYCODE_DPAD_LEFT|KEYCODE_DPAD_RIGHT)
      cmd="input keyevent $1"; i=1
      while [ "$i" -lt "$2" ]; do cmd="$cmd; sleep 0.5; input keyevent $1"; i=$((i + 1)); done
      tv "$cmd"; sleep 0.7 ;;
    *) i=0; while [ "$i" -lt "$2" ]; do key "$1"; i=$((i + 1)); done ;;
  esac
}

# Home, then wait until FireFrame has the focus (every 0.5 s, at most 8 s) and 1 s more for its home screen
# to draw in. Like any navigation key it is always allowed.
home() {
  tv "input keyevent KEYCODE_HOME"
  wait_for_fireframe
  sleep 1
}

# Wait until FireFrame has the focus: every 0.5 s, at most 8 s. False if it never did.
wait_for_fireframe() {
  i=0
  while [ "$i" -lt 16 ]; do
    in_front && return 0
    sleep 0.5; i=$((i + 1))
  done
  return 1
}

# Long OK opens move mode on a dock app: guarded like any OK.
longpress_ok() {
  guard_select "input keyevent --longpress KEYCODE_DPAD_CENTER"
  tv "input keyevent --longpress KEYCODE_DPAD_CENTER"; sleep 1.5
}

# Set dw and dh to the TV's screen size, read once per run. "Override size" (the size the TV really draws at,
# 1920x1080 on a 4K screen) comes after "Physical size" and wins.
screen_size() {
  [ -n "$SIZE" ] || SIZE=$(tv "wm size" | sed -n 's/.*size: *\([0-9]*\)x\([0-9]*\).*/\1 \2/p' | tail -1)
  [ -n "$SIZE" ] || SIZE="1920 1080"
  dw=${SIZE% *}; dh=${SIZE#* }
}

# Tap at (X, Y) in a 1920x1080 layout, scaled to the TV's real screen size.
tap() {
  guard_select "tap $1 $2"
  screen_size
  tv "input tap $(($1 * dw / 1920)) $(($2 * dh / 1080))"
}

# Print the screen as uiautomator dumps it, one <node ...> per line.
screen_nodes() {
  sleep 1 # let the screen settle before reading it
  xml=""
  # uiautomator waits for the screen to be still: a fade or a wiggle can make a dump fail, so it tries three times.
  for _ in 1 2 3; do
    xml=$(tv "rm -f $XML; uiautomator dump $XML >/dev/null 2>&1; cat $XML 2>/dev/null; rm -f $XML")
    [ -n "$xml" ] && break
    sleep 1.5
  done
  printf '%s\n' "$xml" | grep -o '<node [^>]*>'
}

# Print every text="..." and content-desc="..." of the nodes on stdin, one per line.
node_text() {
  grep -o -e ' text="[^"]*"' -e ' content-desc="[^"]*"' | sed -e 's/^ [a-z-]*="//' -e 's/"$//' | grep -v '^$'
}

# Print every text="..." and content-desc="..." on screen, one per line.
screen_text() { screen_nodes | node_text; }

# True if text $1 contains any of the |-separated alternatives in $2.
has_any() {
  oldifs=$IFS; IFS='|'
  for alt in $2; do
    case "$1" in *"$alt"*) IFS=$oldifs; return 0 ;; esac
  done
  IFS=$oldifs
  return 1
}

# Read the screen once into SCREEN, for several assert_seen / assert_absent on a screen that doesn't change, and
# the titles of the open settings pages into TITLES: every page draws its title at (140, 64) in a 1920x1080 layout,
# and nothing else starts there (the clock starts at (140, 60)). The page opened last comes first.
read_screen() {
  nodes=$(screen_nodes)
  SCREEN=$(printf '%s\n' "$nodes" | node_text)
  screen_size
  TITLES=$(printf '%s\n' "$nodes" | grep -F "bounds=\"[$((140 * dw / 1920)),$((64 * dh / 1080))]" | node_text)
}

# PASS if one of the |-separated texts was on screen at the last read_screen.
assert_seen() {
  has_any "$SCREEN" "$1" && return 0
  echo "    not on screen: $1"
  [ "$VERBOSE" = 1 ] && printf '%s\n' "$SCREEN" | sed 's/^/      screen: /'
  return 1
}

# PASS if one of the |-separated texts is on screen.
assert_text() { read_screen; assert_seen "$1"; }

# PASS if one of the |-separated texts was a page title at the last read_screen.
assert_title() {
  has_any "$TITLES" "$1" && return 0
  echo "    no page title: $1"
  [ "$VERBOSE" = 1 ] && printf '%s\n' "$TITLES" | sed 's/^/      title: /'
  return 1
}

# PASS if FireFrame's quick menu, as HomeService prints it in its dump, has one of the |-separated texts.
# uiautomator can't read it: it is drawn in HomeService's overlay window.
assert_dump() {
  txt=$(tv "dumpsys activity service $PKG/.HomeService")
  has_any "$txt" "$1" && return 0
  echo "    not in HomeService dump: $1"
  [ "$VERBOSE" = 1 ] && printf '%s\n' "$txt" | sed 's/^/      dump: /'
  return 1
}

# Tap a top button until $3 (|-separated texts) is on screen: the first tap only focuses a button when
# another one had the focus, the second one clicks it. Never more than two taps. The screen is read after each
# tap, with read_screen: check what opened with assert_seen, which doesn't read it again. False if $3 never showed.
tap_open() {
  tap "$1" "$2"; sleep 1.5
  read_screen
  has_any "$SCREEN" "$3" && return 0
  tap "$1" "$2"; sleep 1.5
  read_screen
  has_any "$SCREEN" "$3"
}

# PASS if none of the texts was on screen at the last read_screen.
assert_absent() {
  has_any "$SCREEN" "$1" || return 0
  echo "    still on screen: $1"
  return 1
}

# PASS if none of the texts is on screen.
assert_no_text() { read_screen; assert_absent "$1"; }

# PASS if the focused window belongs to package $1.
assert_front() {
  f=$(tv "dumpsys window | grep mCurrentFocus")
  case "$f" in *"$1"*) return 0 ;; esac
  echo "    focus: $f"
  return 1
}

# After each scenario: if FireFrame is not in front, go Home. The WARN says the step before left it.
ensure_front() {
  assert_front $PKG && return 0
  echo "WARN  previous step left FireFrame, pressing Home"
  home
}

# Run one check: "check NAME COMMAND..." prints PASS or FAIL, counts it, and returns the result (for "check ... && ...").
check() {
  name=$1; shift
  N=$((N + 1))
  if "$@"; then echo "PASS  $name"; return 0; fi
  echo "FAIL  $name"; F=$((F + 1)); return 1
}

# Like check, for a check that fails for a known reason: "known ISSUE NAME COMMAND...". A failure prints WARN
# with the issue and is not counted. When the issue is fixed, turn it back into a check.
known() {
  issue=$1; name=$2; shift 2
  N=$((N + 1))
  if "$@"; then echo "PASS  $name"; return 0; fi
  echo "WARN  $name (known failure, #$issue, not counted)"; return 1
}

# Seconds as the summary line shows them: "45s", "1m 58s".
duration() {
  if [ "$1" -lt 60 ]; then echo "${1}s"; else echo "$(($1 / 60))m $(($1 % 60))s"; fi
}

finish() {
  echo "$N checks, $F failed, $(duration $(($(date +%s) - START)))"
  [ "$F" -eq 0 ] && exit 0
  exit 1
}

# Wait up to 20 s for the TV to answer over adb.
connect_tv() {
  connect 20 && return 0
  state=$(adb_state)
  echo "    adb state: ${state:-none}"
  return 1
}

# Memory: FireFrame's total PSS (KB) must stay under 200 MB.
memory_ok() {
  mem=$(tv "dumpsys meminfo $PKG" | tr -d ',' | grep TOTAL | grep -v SWAP | head -1 \
    | awk '{for (i = 1; i <= NF; i++) if ($i ~ /^[0-9]+$/) { print $i; exit }}')
  echo "    TOTAL PSS: ${mem:-unknown} KB"
  [ -n "$mem" ] && [ "$mem" -lt 200000 ]
}

# The crash buffer must not mention FireFrame since the run started. Older crashes (an earlier run, a forced
# "am crash") stay on the TV and don't count. Without a start time the whole buffer is read.
no_crash() {
  since=
  [ -n "$CRASH_SINCE" ] && since=" -T '$CRASH_SINCE'"
  if tv "logcat -d -b crash$since 2>/dev/null" | grep -q -F "$PKG"; then
    echo "    crash log mentions $PKG"
    return 1
  fi
  return 0
}

# The HUD activity (quick menu) must really be gone after Back.
hud_gone() {
  n=$(tv "dumpsys activity activities | grep -c HudActivity")
  echo "    HudActivity count: ${n:-none}"
  [ -n "$n" ] && [ "$n" = 0 ]
}

# Amazon's quick menu must not flash or come back after Back: sample the focus 6 times, 0.5 s apart.
no_amazon_menu() {
  i=0
  while [ $i -lt 6 ]; do
    f=$(tv "dumpsys window | grep mCurrentFocus")
    case "$f" in *com.amazon.tv.settings.v2*) echo "    Amazon's menu in focus: $f"; return 1 ;; esac
    i=$((i + 1)); sleep 0.5
  done
  return 0
}

# Amazon's home screen must never take the focus: sample for 10 s, 0.5 s apart.
no_amazon_home() {
  i=0
  while [ $i -lt 20 ]; do
    f=$(tv "dumpsys window | grep mCurrentFocus")
    case "$f" in *com.amazon.tv.launcher/*) echo "    Amazon's home screen in focus: $f"; return 1 ;; esac
    i=$((i + 1)); sleep 0.5
  done
  return 0
}

# Back from a remote. "input keyevent" doesn't reach an accessibility service's key filter (HomeService.onKeyEvent),
# a remote's keys do: so this plugs in a virtual one, a USB HID device adb's shell may create, and unplugs it again.
# It sends the Consumer Control usage AC Back (0x224), which Android reads as KEYCODE_BACK.
REMOTE_BACK_HID='{"id":1,"command":"register","name":"FireFrame test remote","vid":6353,"pid":1,"bus":"usb","descriptor":[5,12,9,1,161,1,21,0,38,255,3,25,0,42,255,3,117,16,149,1,129,0,192]}
{"id":1,"command":"delay","duration":1500}
{"id":1,"command":"report","report":[36,2]}
{"id":1,"command":"delay","duration":80}
{"id":1,"command":"report","report":[0,0]}
{"id":1,"command":"delay","duration":300}'
remote_back() {
  printf '%s\n' "$REMOTE_BACK_HID" | "$ADB" -s "$IP" shell hid - >/dev/null 2>&1
}

# Back from a remote, then wait until FireFrame has the focus (every 0.5 s, at most 8 s). Like any navigation key it
# is always allowed.
back_to_fireframe() {
  remote_back
  wait_for_fireframe && return 0
  echo "    focus: $FOCUS"
  return 1
}

# Gear, then OK on the menu's first entry only: "Amazon home screen" in the same menu would leave FireFrame.
# The menu is checked on tap_open's read of it.
open_settings() {
  tap_open 1742 94 "FireFrame settings|FireFrame-Einstellungen"
  assert_seen "FireFrame settings|FireFrame-Einstellungen" || return 1
  key KEYCODE_DPAD_CENTER
}

# Print the titles of the open pages at the last read_screen on one line: "Night mode, Settings".
titles_line() { printf '%s\n' "$TITLES" | paste -sd, - | sed 's/,/, /g'; }

# Back $1 times, once per open page. PASS if no settings page is left and FireFrame is in front: its home screen.
back_home() {
  keys KEYCODE_BACK "$1"
  read_screen
  [ -z "$TITLES" ] || { echo "    page still open: $(titles_line)"; return 1; }
  assert_front $PKG
}

# The row of the Settings page that has the focus, counted from 0, while ON_SETTINGS is 1: the run visits the
# Settings page once and opens its sub pages from there. Back from a sub page gives the focus back to the row that
# opened it (HomeScreen.closeLayer): ROW counts on that. If it ever changes, OK lands on another row, and rows that
# aren't pages change a setting, so the sub page checks keep to page rows and check the title that opened.
ON_SETTINGS=0 ROW=0

# Open the Settings page from the gear menu. PASS if its title is on screen; its first row has the focus.
open_settings_page() {
  ON_SETTINGS=0 ROW=0
  open_settings || return 1
  read_screen
  assert_title "Settings|Einstellungen" || return 1
  ON_SETTINGS=1
}

# False, and says so, if the Settings page is not open: a sub page check then sends no key at all.
on_settings() {
  [ "$ON_SETTINGS" = 1 ] && return 0
  echo "    Settings page not open"
  return 1
}

# Move the focus to row $1 of the Settings page, from the row that has it.
focus_row() {
  if [ "$1" -gt "$ROW" ]; then keys KEYCODE_DPAD_DOWN $(($1 - ROW))
  elif [ "$1" -lt "$ROW" ]; then keys KEYCODE_DPAD_UP $((ROW - $1)); fi
  ROW=$1
}

# Open the sub page on row $1 of the Settings page. PASS if its title, one of the |-separated texts $2, is on screen.
open_sub_page() {
  on_settings || return 1
  focus_row "$1"
  key KEYCODE_DPAD_CENTER
  read_screen
  assert_title "$2"
}

# Back from a sub page. PASS if the Settings page is the only page left open.
back_to_settings() {
  key KEYCODE_BACK
  read_screen
  case "$TITLES" in *"
"*) echo "    pages open: $(titles_line)"; return 1 ;; esac
  assert_title "Settings|Einstellungen"
}

# A sub page opens from the Settings page, and Back returns to it: "sub_page_round_trip ROW TITLES", as
# open_sub_page takes them.
sub_page_round_trip() { open_sub_page "$1" "$2" && back_to_settings; }

# The Dock and apps page, the 8th row, opens and Back returns to the Settings page. On the way, remember how Down
# opens all apps is set, the 5th row, on screen as the page opens: section 7 turns it off for Move mode and puts
# it back. It is Off by default.
dock_round_trip() {
  open_sub_page 7 "Dock and apps|Dock und Apps" || return 1
  DOWN_WAS=$(row_value "Down opens all apps|Nach unten öffnet alle Apps")
  back_to_settings
}

# Remember how Quick menu (Beta) is set, the 11th row: section 6 turns it on for its checks and puts it back. It
# is Off by default. Then one Back: PASS if it returns home.
settings_back_home() {
  on_settings || return 1
  focus_row 10 # no OK on these rows: Language would switch the language
  read_screen
  HUD_WAS=$(row_value "Quick menu|Schnellmenü")
  ON_SETTINGS=0
  back_home 1
}

# Run a check on the Settings page, as check takes it. If it fails, go Home and open the Settings page again, so
# a sub page that didn't open or close hides none of the checks after it.
settings_check() {
  check "$@" && return 0
  home
  open_settings_page >/dev/null
  return 1
}

# The value shown next to a settings row at the last read_screen: the text after its title, one of the
# |-separated texts $1. Empty if the row wasn't on screen.
row_value() {
  printf '%s\n' "$SCREEN" | grep -A1 -E "^($1)" | sed -n 2p
}

# The Setup guide opens with the intent that fireframe.sh setup uses, and Back closes it. Only Back is pressed, so
# nothing is chosen.
guide_round_trip() {
  tv am start -n $PKG/.MainActivity --es welcome run >/dev/null 2>&1; sleep 3
  assert_text "Welcome to FireFrame|Willkommen bei FireFrame" || return 1
  key KEYCODE_BACK
  assert_no_text "Welcome to FireFrame|Willkommen bei FireFrame" || return 1
  assert_front $PKG
}

# test/device.sh sources this file for its functions only.
[ "${TEST_DEVICE_LIB:-}" = 1 ] && return 0

VERBOSE=0
[ "$1" = -v ] && { VERBOSE=1; shift; }
[ -n "$1" ] || { echo "usage: ./test-device.sh [-v] <tv-ip>" >&2; exit 1; }
IP=$1
# shellcheck source=scripts/adb.sh
. "$(dirname "$0")/scripts/adb.sh" # adb, tv and connect, shared with fireframe.sh
adb_setup
START=$(date +%s)

echo "FireFrame device test on $IP"

# 1. adb connects. Without it nothing else can run.
check "adb connects" connect_tv
[ "$F" -eq 0 ] || finish
CRASH_SINCE=$(tv "date '+%m-%d %H:%M:%S.000'")

# 2. Home button opens FireFrame, and Amazon's home screen must not take the focus in the 10 s after Home.
key KEYCODE_HOME
check "Home never shows Amazon's home screen" no_amazon_home
check "Home opens FireFrame" assert_front $PKG
ensure_front

# 3. Settings pages, in one visit: the Settings page opens, each sub page opens from it and Back returns to it,
#    then one more Back returns home. Their rows are checked by the unit tests (SettingsMenuTests). Night mode is
#    the 7th row of the Settings page, Dock and apps the 8th.
settings_check "settings page opens" open_settings_page
settings_check "night mode page opens, Back returns to settings" sub_page_round_trip 6 "Night mode|Nachtmodus"
settings_check "dock and apps page opens, Back returns to settings" dock_round_trip
check "Back from the settings page returns home" settings_back_home || home
ensure_front

# 5. The grid button opens the app drawer. Back closes it.
tap_open 1642 94 "Apps"
check "app drawer opens" assert_seen "Apps"
key KEYCODE_BACK; sleep 1
ensure_front

# 6. The quick menu (HUD) shows its five choices. One Back closes it, and Amazon's menu must not come back.
case "$HUD_WAS" in Off|Aus) tv "am start -n $PKG/.MainActivity --es set hud=on" >/dev/null; sleep 3 ;; esac
tv "am start -a com.amazon.device.settings.action.SHOW_HUD" >/dev/null; sleep 4
check "quick menu: Profile" assert_dump "Profile|Profil"
check "quick menu: Apps" assert_dump "Apps"
check "quick menu: Sleep" assert_dump "Sleep|Ruhemodus"
check "quick menu: Mirror display" assert_dump "Mirror display|Display duplizieren"
check "quick menu: Settings" assert_dump "Settings|Einstellungen"
key KEYCODE_BACK
check "FireFrame quick menu closed" assert_dump "quick menu: closed"
check "Amazon's menu does not come back after Back" no_amazon_menu
check "back on FireFrame after quick menu" assert_front $PKG
check "quick menu activity closed" hud_gone
case "$HUD_WAS" in Off|Aus) tv "am start -n $PKG/.MainActivity --es set hud=off" >/dev/null; sleep 2 ;; esac
ensure_front

# 7. Move mode: long-press OK on a dock app. Back must leave it. The hint can't always be read: the tiles
#    wiggle, and uiautomator won't dump a moving screen, so that one is only a WARN.
# Down opens all apps would open the App drawer from the dock: off for this step, and back on after it.
case "$DOWN_WAS" in On|An) tv "am start -n $PKG/.MainActivity --es set down_apps=off" >/dev/null; sleep 2 ;; esac
home
key KEYCODE_DPAD_DOWN # focus the dock
longpress_ok
if assert_text "Move|Verschieben"; then
  N=$((N + 1)); echo "PASS  move mode shows its hint"
else
  echo "WARN  move mode: hint not readable while the tiles wiggle (not counted)"
fi
key KEYCODE_BACK; sleep 1
read_screen
check "move hint gone (Verschieben)" assert_absent "Verschieben"
check "move hint gone (Move)" assert_absent "Move"
check "back on FireFrame after move mode" assert_front $PKG
ensure_front
case "$DOWN_WAS" in On|An) tv "am start -n $PKG/.MainActivity --es set down_apps=on" >/dev/null; sleep 2 ;; esac

# 7b. The setup guide opens, and Back closes it. Its screens are checked by the unit tests (SettingsMenuTests).
home
check "setup guide opens, Back closes it" guide_round_trip
ensure_front

# 7c. "Amazon home screen" (the gear menu's third entry) leaves FireFrame for Amazon's HomeActivity. Back there
# brings FireFrame back, for remotes whose Home doesn't reach the stick.
home
if tap_open 1742 94 "Amazon home screen|Amazon-Startbildschirm"; then
  keys KEYCODE_DPAD_DOWN 2
  key KEYCODE_DPAD_CENTER; sleep 2
  # Only then does Back test anything: with FireFrame still in front it would pass at once.
  check "Amazon home screen opens from the gear menu" assert_front HomeActivity \
    && check "Back on Amazon's home screen brings FireFrame back" back_to_fireframe
else
  check "gear menu offers Amazon home screen" false
fi
ensure_front

# 8. Memory stays under 200 MB.
check "memory under 200 MB" memory_ok

# 9. No crash logged for FireFrame.
check "no FireFrame crash in crash log" no_crash

# 10. End on the home screen.
home
check "ends on FireFrame home" assert_front $PKG

finish
