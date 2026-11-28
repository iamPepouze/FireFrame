# shellcheck shell=sh
# The adb plumbing and the Fire OS table, shared by fireframe.sh and test-device.sh. Both source this file,
# set IP to the TV's address and call adb_setup. Only functions: sourcing it runs nothing.

# Adds :5555 to IP when it has no port, and finds adb (on the PATH, then the usual SDK folders).
adb_setup() {
  case "$IP" in *:*|emulator-*) ;; *) IP=$IP:5555 ;; esac
  ADB=$(command -v adb || true)
  for a in /opt/homebrew/share/android-commandlinetools/platform-tools/adb "$HOME/Library/Android/sdk/platform-tools/adb" "$HOME/Android/Sdk/platform-tools/adb"; do
    [ -n "$ADB" ] || { [ -x "$a" ] && ADB=$a; }
  done
  [ -n "$ADB" ] || { echo "adb not found. macOS: brew install --cask android-platform-tools" >&2; exit 1; }
}

# Runs a command on the TV and prints its output. </dev/null: adb would eat read loops.
tv() { "$ADB" -s "$IP" shell "$@" </dev/null | tr -d '\r'; }

adb_state() { "$ADB" -s "$IP" get-state 2>/dev/null || true; }

# connect <seconds>: connects to the TV, waiting up to <seconds> for "Allow debugging" to be accepted.
# Returns success or failure; the caller decides what a failure means.
connect() {
  "$ADB" connect "$IP" >/dev/null 2>&1 || true
  [ "$(adb_state)" = device ] && return 0
  echo "Look at the TV: choose \"Always allow from this computer\" and press OK."
  waited=0
  while [ "$waited" -lt "$1" ]; do
    sleep 2; waited=$((waited + 2))
    "$ADB" connect "$IP" >/dev/null 2>&1 || true
    [ "$(adb_state)" = device ] && return 0
  done
  return 1
}

# The Fire OS table: fireos <sdk> name|message|home. Fire OS 6, 7 and 8 are Android 7.1, 9 and 11.
# home is how FireFrame gets the Home button there: "logwatcher" (HomeWatcher, which needs READ_LOGS and
# the overlay permission) or "accessibility" (HomeService, and installing updates needs the installer
# permission). The split at SDK 26 is the same as HomeWatcher.wanted() on the Java side: change both.
# Nothing outside this table compares SDK numbers.
fireos() {
  case "$1" in
    25) fo_name="Fire OS 6"; fo_home=logwatcher
        fo_msg="Fire OS 6: works, with the differences in the README (FireFrame watches the system log for Home)." ;;
    28) fo_name="Fire OS 7"; fo_home=accessibility
        fo_msg="Fire OS 7: tested by the project (Fire TV Stick HD, 4K Max 1st gen)." ;;
    30) fo_name="Fire OS 8"; fo_home=accessibility
        fo_msg="Fire OS 8: tested (Fire TV Stick 4K Plus 2025, model AFTMA08C15, Fire OS 8.1.5.8 and 8.1.8.6). Updates need one OK on the TV, since Android 11 can't install silently." ;;
    *) fo_name=""
       fo_msg="This Android version has not been tested. It may still work; please report what you see (Issues on GitHub)."
       case "$1" in ''|*[!0-9]*) fo_home=accessibility ;; *) if [ "$1" -lt 26 ]; then fo_home=logwatcher; else fo_home=accessibility; fi ;; esac ;;
  esac
  case "$2" in
    name) echo "$fo_name" ;;
    message) echo "$fo_msg" ;;
    home) echo "$fo_home" ;;
  esac
}

sdk() { tv getprop ro.build.version.sdk; }
