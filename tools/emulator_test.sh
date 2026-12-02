#!/usr/bin/env bash
# Drives the real app on an Android emulator (or a phone) through adb, the way a person would:
# it taps what is on the screen, reads the screen back with `uiautomator dump`, and watches logcat.
# Run by .github/workflows/emulator.yml. Usage:
#   bash tools/emulator_test.sh build-out/OpenIRRemote.apk build-out/EmuTestHelper.apk emu-out
# The helper app (tools/emulator/helper) is test-only: it sets the clipboard, because adb cannot type
# accented letters, no-break spaces or line breaks, and it adds an "EmuTest files" folder to the
# system file picker, so the app's own Open and Save screens are used for real.
# Output: emu-out/ gets a screenshot and a screen dump for each step, the toasts seen, logcat and
# summary.txt. The exit code is 1 when any check failed.
# Needs: adb on PATH with one device connected, and python3 (for tools/emulator/ui.py).
# Never give it real Sinric Pro keys: it saves made-up ones and expects the server to refuse them.

# No pipefail: many checks are "cmd | grep -q", and grep -q stopping early would fail the pipe.
set -u
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK="${1:?Give the app APK}"
HELPER="${2:?Give the helper APK}"
OUT="${3:-emu-out}"
PKG=org.openirremote
HPKG=org.openirremote.emutest
UIPY="$ROOT/tools/emulator/ui.py"
mkdir -p "$OUT/shots" "$OUT/ui"
: > "$OUT/toasts.txt"
SEQ=0          # numbers the screenshots and dumps in order
CUR=""         # the newest screen dump
POS=""         # "x y" found by the last wait_for
RESULTS=()     # one "PASS name" or "FAIL name: why" per flow
FLOW_OK=1
SDK=0

log() { echo "[$(date +%H:%M:%S)] $*"; }
fail() { log "FAIL: $*"; FLOW_OK=0; FLOW_WHY="${FLOW_WHY:+$FLOW_WHY; }$*"; return 1; }
ok() { log "ok: $*"; }
sh() { adb shell "$@" | tr -d '\r'; }
ui() { python3 "$UIPY" "$@"; }

# ------------------------------------------------------------------ the screen

# Saves the screen's element tree to a file. Retries, because uiautomator sometimes reports
# "could not get idle state" while a screen is still settling.
dump() {
  local name="${1:-screen}" f i
  SEQ=$((SEQ + 1))
  f="$OUT/ui/$(printf %03d $SEQ)-$name.xml"
  for i in 1 2 3 4 5 6; do
    adb shell rm -f /sdcard/emu-ui.xml >/dev/null 2>&1
    adb shell uiautomator dump /sdcard/emu-ui.xml >/dev/null 2>&1
    adb shell cat /sdcard/emu-ui.xml 2>/dev/null > "$f"
    if grep -q "<hierarchy" "$f"; then CUR="$f"; return 0; fi
    sleep 1
  done
  log "could not dump the screen ($name)"
  return 1
}

# A screenshot and a dump, with every text on the screen printed into the log.
shot() {
  local name="$1"
  dump "$name" || return 0
  adb exec-out screencap -p > "$OUT/shots/$(printf %03d $SEQ)-$name.png" 2>/dev/null
  log "screen $(printf %03d $SEQ)-$name:"
  ui texts "$CUR" || true
}

# Closes "System UI isn't responding" style dialogs from a slow emulator (they are not the app's).
system_dialog() {
  if ui has "$CUR" ".*(isn.t responding|keeps stopping|has stopped).*"; then
    log "system dialog on screen:"; ui texts "$CUR"
    local p; p="$(ui find "$CUR" "(wait|close app|ok)")" && adb shell input tap $p
    sleep 2
  fi
}

# Waits until something matching PATTERN is on the screen; sets POS to its centre.
wait_for() {
  local pattern="$1" timeout="${2:-20}" end=$((SECONDS + ${2:-20}))
  while :; do
    if dump wait && POS="$(ui find "$CUR" "$pattern")"; then return 0; fi
    [ $SECONDS -ge $end ] && { log "not on screen after ${timeout}s: $pattern"; [ -n "$CUR" ] && ui texts "$CUR"; return 1; }
    system_dialog
    sleep 1
  done
}

tap_on() { wait_for "$@" && adb shell input tap $POS && sleep 1; }

# Taps the first PATTERN that comes after ANCHOR on the current screen.
tap_after() { local p; p="$(ui after "$CUR" "$1" "$2")" || return 1; adb shell input tap $p; sleep 1; }

# Long screens: swipes until PATTERN shows (down first, then back up). Sets POS.
scroll_to() {
  local pattern="$1" i w h
  dump scroll || return 1
  POS="$(ui find "$CUR" "$pattern")" && return 0
  read -r w h < <(ui size "$CUR")
  for i in $(seq 1 8); do
    adb shell input swipe $((w / 2)) $((h * 3 / 4)) $((w / 2)) $((h / 3)) 300; sleep 1
    dump scroll && POS="$(ui find "$CUR" "$pattern")" && return 0
  done
  for i in $(seq 1 12); do
    adb shell input swipe $((w / 2)) $((h / 3)) $((w / 2)) $((h * 3 / 4)) 300; sleep 1
    dump scroll && POS="$(ui find "$CUR" "$pattern")" && return 0
  done
  log "could not scroll to: $pattern"; return 1
}

scroll_tap() { scroll_to "$1" && adb shell input tap $POS && sleep 1; }

# The title bar shows TEXT (a TextView, so a name box holding the same text does not count).
title_is() { dump title && ui has "$CUR" "$1" ".TextView"; }

# ------------------------------------------------------------------ keyboard, clipboard, toasts

# "true" or "false": is the on-screen keyboard showing?
ime_shown() {
  local v
  v="$(sh dumpsys input_method | grep -oE 'mInputShown=(true|false)' | head -n 1 | cut -d= -f2)"
  echo "${v:-unknown}"
}

hide_keyboard() { [ "$(ime_shown)" = "true" ] && adb shell input keyevent KEYCODE_BACK && sleep 1; return 0; }

# Types plain ASCII letters, digits and dashes (adb's "input text" cannot do more).
type_ascii() { adb shell input text "${1// /%s}"; sleep 1; }

# Puts any text on the clipboard through the helper app.
clip() {
  local b64 before end
  b64="$(printf '%s' "$1" | base64 | tr -d '\n')"
  before="$(adb logcat -d -s EmuHelper:I | grep -c 'clip set')"
  adb shell am start -W -n "$HPKG/.Clip" --es b64 "$b64" >/dev/null
  end=$((SECONDS + 15))
  while [ "$(adb logcat -d -s EmuHelper:I | grep -c 'clip set')" -le "$before" ]; do
    [ $SECONDS -ge $end ] && { log "the helper did not set the clipboard"; return 1; }
    sleep 0.5
  done
  sleep 1
}

# Clears the text box at POS and pastes the clipboard into it.
paste_into() {
  adb shell input tap $POS; sleep 0.5
  adb shell input keyevent KEYCODE_MOVE_END
  adb shell input keyevent $(printf '67 %.0s' $(seq 1 40))
  adb shell input keyevent KEYCODE_PASTE; sleep 1
}

clear_and_type() {
  adb shell input tap $POS; sleep 0.5
  adb shell input keyevent KEYCODE_MOVE_END
  adb shell input keyevent $(printf '67 %.0s' $(seq 1 40))
  type_ascii "$1"
}

# Runs a command (a tap) and checks a toast matching PATTERN was shown. Toasts are not in screen
# dumps, so this listens to the accessibility events instead, which carry each toast's text.
expect_toast() {
  local pattern="$1"; shift
  adb shell rm -f /data/local/tmp/emu-ev.txt
  adb shell 'uiautomator events > /data/local/tmp/emu-ev.txt 2>&1 & p=$!; sleep 7; kill $p' >/dev/null 2>&1 &
  local bg=$!
  sleep 2
  "$@"
  wait $bg
  local ev; ev="$(sh cat /data/local/tmp/emu-ev.txt | grep -i 'NOTIFICATION_STATE_CHANGED' || true)"
  { echo "--- step $SEQ, expecting: $pattern"; echo "$ev"; } >> "$OUT/toasts.txt"
  if echo "$ev" | grep -qiE "$pattern"; then ok "toast: $(echo "$ev" | grep -oiE "Text: \[[^]]*\]" | head -n 1)"; return 0; fi
  log "toast events seen: ${ev:-none}"
  return 1
}

# ------------------------------------------------------------------ app state

launch() { adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$PKG/.MainActivity" >/dev/null; sleep 1; }
go_home() { adb shell input keyevent KEYCODE_HOME; sleep 1; }
app_pid() { sh pidof "$PKG" 2>/dev/null || sh "ps -A 2>/dev/null || ps" | awk -v p="$PKG" '$NF==p{print $2}'; }
in_front() { sh dumpsys window | grep -E 'mCurrentFocus' | grep -q "$PKG/"; }
# The app's power shortcut as dumpsys prints it (only this app uses "power-" ids). The whole dump is
# kept in the output folder for each look.
shortcut_line() {
  sh dumpsys shortcut > "$OUT/dumpsys-shortcut-$SEQ.txt"
  grep -E "id=power-" "$OUT/dumpsys-shortcut-$SEQ.txt" | head -n 1
}
# The shortcut's flag bits from dumpsys (ShortcutInfo: FLAG_PINNED 0x2, FLAG_DISABLED 0x40). The short
# letter codes after them differ between Android versions, so the bits are read instead.
shortcut_flag() { local f; f="$(echo "$1" | grep -oE 'flags=0x[0-9a-fA-F]+' | head -n 1 | cut -d= -f2)"; [ -n "$f" ] && [ $(( f & $2 )) -ne 0 ]; }

# Main screen, scrolled to the top, with no dialog open.
home_screen() {
  launch
  local i
  for i in 1 2 3 4; do
    dump home && ui has "$CUR" "Devices" && return 0
    adb shell input keyevent KEYCODE_BACK; sleep 1
  done
  launch; wait_for "Devices" 15
}

open_device() {
  home_screen || return 1
  scroll_tap "$1" || return 1
  wait_for "Buttons" 15
}

rotate() { adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation "$1"; sleep 3; }

# Lines in logcat that mean a crash or a freeze. Every FATAL EXCEPTION fails the run; an ANR fails it
# when it is the app's (an ANR in the emulator's own system apps is only reported).
crashes() { grep -E "FATAL EXCEPTION|ANR in " "$OUT/logcat.txt" || true; }
app_crashed() {
  grep -q "FATAL EXCEPTION" "$OUT/logcat.txt" && return 0
  grep -qE "ANR in $PKG( |$)" "$OUT/logcat.txt"
}

# ------------------------------------------------------------------ flows

# A flow is one thing a person does. Each one records PASS or FAIL and the run goes on.
flow() {
  local name="$1"; shift
  FLOW_OK=1; FLOW_WHY=""
  log "=== $name"
  "$@" || FLOW_OK=0
  if app_crashed; then FLOW_OK=0; FLOW_WHY="${FLOW_WHY:+$FLOW_WHY; }crash or ANR in logcat"; crashes; fi
  if [ $FLOW_OK = 1 ]; then RESULTS+=("PASS  $name"); else RESULTS+=("FAIL  $name: ${FLOW_WHY:-a step did not complete}"); fi
  log "=== $name: $([ $FLOW_OK = 1 ] && echo PASS || echo FAIL)"
}

NO_BLASTER=1
FIRE_ACTION=org.openirremote.FIRE

f_first_launch() {
  launch
  wait_for "Devices" 30 || { fail "the home screen did not open"; return 1; }
  shot first-launch
  if ui has "$CUR" ".*no IR blaster.*"; then ok "says the phone has no IR blaster"
  else NO_BLASTER=0; log "note: this device reports an IR blaster, so sends are expected to work"; fi
  ui has "$CUR" "No devices yet.*" || fail "no 'No devices yet' text"
  ui has "$CUR" "Voice control: off.*" || fail "voice control status is not 'off'"
  [ "$(ime_shown)" != "true" ] || fail "keyboard open on the home screen"
  return $((1 - FLOW_OK))
}

f_add_device() {
  home_screen || return 1
  scroll_tap "Add a device" || { fail "no Add a device button"; return 1; }
  wait_for "Name the device" 10 || { fail "the name dialog did not open"; return 1; }
  shot name-dialog
  type_ascii "Test TV"
  hide_keyboard
  tap_on "Add" 10 || { fail "no Add button in the dialog"; return 1; }
  wait_for "Buttons" 15 || { fail "the device page did not open"; return 1; }
  sleep 1
  shot device-page
  title_is "Test TV" || fail "the title bar does not say Test TV"
  ui has "$CUR" "No buttons yet.*" || fail "no 'No buttons yet' text"
  local k; k="$(ime_shown)"
  log "keyboard on the new device page: $k"
  [ "$k" = "false" ] || fail "the keyboard is not closed on the device page (state: $k)"
  # Control: tapping the name box must open the keyboard, so the check above can see a keyboard.
  scroll_to "^Name$" && tap_after "^Name$" "@EditText"; sleep 1
  k="$(ime_shown)"; log "keyboard after tapping the name box: $k"
  [ "$k" = "true" ] || fail "the keyboard check cannot see the keyboard (state after a tap: $k)"
  hide_keyboard
  return $((1 - FLOW_OK))
}

# Adds a button through "Type a code". $1 name, $2 code (pasted), $3 "ok" or a regex for the error message.
add_code() {
  local name="$1" code="$2" want="$3"
  if [ -n "$code" ]; then clip "$code" || { fail "clipboard for $name"; return 1; }; fi
  scroll_tap "Type a code" || { fail "no Type a code button"; return 1; }
  wait_for "Add a button" 10 || { fail "the Add a button dialog did not open"; return 1; }
  dump add && tap_after "Button name" "@EditText" || { fail "no button name box"; return 1; }
  type_ascii "$name"
  dump add && POS="$(ui after "$CUR" "Code:.*" "@EditText")" || { fail "no code box"; return 1; }
  if [ -n "$code" ]; then
    paste_into
    dump pasted
    local got; got="$(ui attr "$CUR" "@EditText" text >/dev/null; ui after "$CUR" "Code:.*" "@EditText" >/dev/null && python3 - "$CUR" <<'PY'
import sys, xml.etree.ElementTree as ET
data = open(sys.argv[1], encoding="utf-8").read()
nodes = list(ET.fromstring(data[data.find("<hierarchy"):]).iter("node"))
edits = [n for n in nodes if n.get("class", "").endswith("EditText")]
print(repr(edits[-1].get("text", "")) if edits else "none")
PY
)"
    log "code box holds: $got"
  fi
  hide_keyboard
  tap_on "Save" 10 || { fail "no Save in the dialog"; return 1; }
  sleep 1
  if [ "$want" = "ok" ]; then
    dump after-save
    if ui has "$CUR" "Cannot read this code"; then
      shot "refused-$name"; fail "$name was refused"; tap_on "OK" 5; tap_on "Cancel" 5; return 1
    fi
    scroll_to "$name" || { fail "button $name is not on the page"; return 1; }
    ok "button $name added"
  else
    wait_for "Cannot read this code" 10 || { shot "no-error-$name"; fail "$name: no 'Cannot read this code' message"; return 1; }
    shot "refused-$name"
    if ui has "$CUR" "$want"; then ok "$name refused with the right message"
    else fail "$name: the message does not match $want"; fi
    tap_on "OK" 5 || fail "no OK on the message"
    tap_on "Cancel" 5 || fail "no Cancel on the Add a button dialog"
  fi
  in_front || fail "the app is not in front after $name"
}

f_codes() {
  open_device "Test TV" || { fail "cannot open Test TV"; return 1; }
  local nbsp=$' ' nl=$'\n'
  add_code Power "NEC 0x04 0x08" ok
  add_code Raw "RAW 38000 9000 4500 560 560 560" ok
  add_code Pronto "0000 006D 0002 0000 0156 00AB 0015 0040" ok
  add_code Flip "type: parsed${nl}protocol: NECext${nl}address: EE 87 00 00${nl}command: 5D A0 00 00" ok
  add_code Colon "NEC: 0x04 0x09" ok
  add_code Nbsp "NEC${nbsp}0x04${nbsp}0x0A" ok
  add_code Commas ",,,," "Not a code I can read.*"
  add_code Empty "" "The code is empty"
  add_code HugeRaw "RAW 38000 9000 4500 99999999999" "Number too large.*"
  add_code HugeNec "NEC 99999999999999999999 1" "Not a number.*"
  add_code TwoTimes "RAW 38000 9000 4500" "RAW needs a frequency and at least three times"
  add_code NecRange "NEC 0x100 0x01" "NEC address must be 0 to 0xFF"
  add_code Unknown "FOO 1 2" "Unknown protocol .FOO.*"
  shot buttons
  return $((1 - FLOW_OK))
}

f_press() {
  open_device "Test TV" || { fail "cannot open Test TV"; return 1; }
  scroll_to "Power" || { fail "no Power button"; return 1; }
  local p="$POS" want="Power: This phone has no IR blaster"
  [ $NO_BLASTER = 1 ] || want="."
  expect_toast "$want" adb shell input tap $p || fail "no '$want' message after a press"
  sleep 1; in_front || fail "the app is not in front after a press"
  if [ $NO_BLASTER = 0 ]; then grep -q "sent NEC 0x04 0x08" "$OUT/logcat.txt" || fail "no 'sent' line in logcat"; fi
  # The long press opens the edit dialog; check it shows the stored code, then close it.
  adb shell input swipe ${p% *} ${p#* } ${p% *} ${p#* } 1200; sleep 1
  wait_for "Edit Power" 10 && shot edit-dialog && { ui has "$CUR" "NEC 0x04 0x08" || fail "the edit dialog does not show the code"; }
  adb shell input keyevent KEYCODE_BACK; sleep 1; hide_keyboard
  dump && ui has "$CUR" "Edit Power" && { adb shell input keyevent KEYCODE_BACK; sleep 1; }
  return $((1 - FLOW_OK))
}

f_shortcut_pin() {
  open_device "Test TV" || { fail "cannot open Test TV"; return 1; }
  scroll_tap "Add a power shortcut to the home screen" || { fail "no shortcut button"; return 1; }
  if wait_for "(add automatically|add to home screen|add)" 15; then
    shot pin-dialog
    adb shell input tap $POS; sleep 2
  else
    fail "the launcher did not ask to place the shortcut"; return 1
  fi
  local line i
  for i in 1 2 3 4 5; do line="$(shortcut_line)"; shortcut_flag "$line" 0x2 && break; sleep 2; done
  log "dumpsys shortcut: $line"
  shortcut_flag "$line" 0x2 || fail "the shortcut is not pinned"
  echo "$line" | grep -q "shortLabel=Test TV" || fail "the shortcut label is not Test TV"
  return $((1 - FLOW_OK))
}

f_rename() {
  open_device "Test TV" || { fail "cannot open Test TV"; return 1; }
  scroll_to "^Name$" || { fail "no Name box"; return 1; }
  POS="$(ui after "$CUR" "^Name$" "@EditText")" || { fail "no Name box"; return 1; }
  clear_and_type "Bedroom TV"
  hide_keyboard
  # Leaving the page saves it; the title bar must change while the page stays open.
  go_home
  launch
  wait_for "Buttons" 10 || { fail "the device page did not come back"; return 1; }
  shot renamed
  title_is "Bedroom TV" || fail "the title bar does not say Bedroom TV after the rename"
  local line; line="$(shortcut_line)"; log "dumpsys shortcut: $line"
  if [ -n "$line" ]; then echo "$line" | grep -q "shortLabel=Bedroom TV" || fail "the pinned shortcut still has the old label"
  else log "no pinned shortcut to check"; fi
  home_screen && { ui has "$CUR" "Bedroom TV" || fail "the home screen does not list Bedroom TV"; }
  return $((1 - FLOW_OK))
}

f_main_power() {
  home_screen || return 1
  shot home-with-device
  POS="$(ui after "$CUR" "Bedroom TV" "Power")" || { fail "no Power button next to Bedroom TV"; return 1; }
  local p="$POS" want="Bedroom TV: (sending Power|failed .This phone has no IR blaster.)"
  [ $NO_BLASTER = 1 ] || want="Bedroom TV: (sending|sent)"
  expect_toast "$want" adb shell input tap $p || fail "no message after the home-screen Power button"
  sleep 3; in_front || fail "the app is not in front after the home-screen Power button"
  return $((1 - FLOW_OK))
}

f_shortcut_tap() {
  go_home; go_home
  dump launcher
  local i w h
  read -r w h < <(ui size "$CUR")
  # The launcher may put the shortcut on a later home-screen page.
  for i in 1 2 3; do
    POS="$(ui find "$CUR" "Bedroom TV")" && break
    adb shell input swipe $((w * 4 / 5)) $((h / 2)) $((w / 5)) $((h / 2)) 300; sleep 1
    dump launcher
  done
  shot launcher
  local want="Bedroom TV: (sending Power|failed .This phone has no IR blaster.)"
  [ $NO_BLASTER = 1 ] || want="Bedroom TV: (sending|sent)"
  if [ -n "$POS" ] && ui has "$CUR" "Bedroom TV"; then
    local p="$POS"
    expect_toast "$want" adb shell input tap $p || fail "no message after tapping the home-screen shortcut"
  else
    # Not found on the launcher: start the shortcut's own intent (the same one the launcher sends).
    log "note: the shortcut icon was not found on the launcher pages, so its intent is started directly"
    local id; id="$(shortcut_line | grep -oE 'id=power-[0-9a-f-]+' | head -n 1 | cut -d- -f2-)"
    [ -n "$id" ] || { fail "no shortcut id in dumpsys"; return 1; }
    expect_toast "$want" adb shell am start -n "$PKG/.FireActivity" -a "$FIRE_ACTION" --es device "$id" --ez on true \
      || fail "no message after starting the shortcut's intent"
  fi
  go_home
  return $((1 - FLOW_OK))
}

# Opens the helper's "EmuTest files" folder in the system file picker (open or save screen).
# The picker may start with its side list of places open or closed. Tapping a place in the side list
# opens it and closes the list; while the list is shown, "Downloads" is on the screen too.
pick_root() {
  local end=$((SECONDS + 40)) p taps=0
  while [ $SECONDS -lt $end ]; do
    dump picker || { sleep 1; continue; }
    if ui has "$CUR" "EmuTest files"; then
      if ! ui has "$CUR" "(Downloads|Recent|Images|Videos|Audio)" || [ $taps -ge 2 ]; then return 0; fi
      p="$(ui find "$CUR" "EmuTest files")" && adb shell input tap $p; taps=$((taps + 1)); sleep 2; continue
    fi
    if p="$(ui find "$CUR" "(Show roots|Open navigation drawer)")"; then adb shell input tap $p; sleep 2; continue; fi
    sleep 1
  done
  shot picker-stuck
  return 1
}

pick_file() {
  local name="$1"
  wait_for ".*" 10
  sleep 2; dump picker
  if ! POS="$(ui find "$CUR" "$name")"; then
    pick_root || { fail "cannot find the EmuTest files folder in the picker"; return 1; }
    wait_for "$name" 15 || { shot picker; fail "the picker does not list $name"; return 1; }
  fi
  shot "picker-$2"
  adb shell input tap $POS; sleep 2
}

put_fixture() {
  # Copies a made-up .ir file into the helper's folder under the name the picker will show.
  adb shell "run-as $HPKG sh -c 'mkdir -p files/in && cat > \"files/in/$2\"'" < "$1"
  sh "run-as $HPKG ls files/in" | grep -qF "$2" || { fail "could not copy $2 to the helper"; return 1; }
}

import_file() {
  local fixture="$1" shown="$2" title="$3" report="$4" tag="$5"
  home_screen || return 1
  scroll_tap "Add a device from a .ir code file" || { fail "no import button"; return 1; }
  pick_file "$shown" "$tag" || return 1
  wait_for "OK" 15 || { fail "no import report for $shown"; return 1; }
  shot "imported-$tag"
  ui has "$CUR" "$report" || fail "the import report for $shown does not match '$report'"
  tap_on "OK" 5
  title_is "$title" || fail "the new device is not called '$title'"
  ok "imported $shown as $title"
}

f_import() {
  put_fixture "$ROOT/tools/emulator/fixtures/Sample_TV.ir" "Sample_TV.ir" || return 1
  put_fixture "$ROOT/tools/emulator/fixtures/accented.ir" "Télé_salon.ir" || return 1
  put_fixture "$ROOT/tools/emulator/fixtures/no-name.ir" "_.ir" || return 1
  import_file x "Sample_TV.ir" "Sample TV" "Added 3 buttons\. Skipped:.*Odd.*Kaseikyo.*" sample
  import_file x "Télé_salon.ir" "Télé salon" "Added 1 button\." accented
  import_file x "_.ir" "New device" "Added 1 button\." no-name
  home_screen && shot home-after-import
  local n; for n in "Sample TV" "Télé salon" "New device"; do ui has "$CUR" "$n" || fail "the home screen does not list $n"; done
  return $((1 - FLOW_OK))
}

export_device() {
  local device="$1" file="$2"
  open_device "$device" || { fail "cannot open $device"; return 1; }
  scroll_tap "Share these buttons as a .ir file" || { fail "no share button"; return 1; }
  wait_for ".*" 10; sleep 2
  pick_root || { fail "cannot find the EmuTest files folder in the save screen"; return 1; }
  hide_keyboard
  shot "save-$file"
  tap_on "(save)" 10 || { fail "no Save button in the save screen"; return 1; }
  sleep 2
  local listing; listing="$(sh "run-as $HPKG ls files/out")"
  log "files saved: $listing"
  echo "$listing" | grep -qxF "$file" || { fail "$file was not saved"; return 1; }
  sh "run-as $HPKG cat \"files/out/$file\"" > "$OUT/exported-$SEQ.ir"
  log "saved file:"; cat "$OUT/exported-$SEQ.ir"
  grep -q "^name: Power$" "$OUT/exported-$SEQ.ir" || fail "$file has no Power button"
  grep -q "^Filetype: IR signals file$" "$OUT/exported-$SEQ.ir" || fail "$file is not a Flipper .ir file"
}

f_export() {
  export_device "Bedroom TV" "Bedroom_TV.ir"
  export_device "Télé salon" "Télé_salon.ir"
  return $((1 - FLOW_OK))
}

SINRIC_DEVICE=0123456789abcdef01234567   # made up
SINRIC_KEY=00000000-0000-0000-0000-emutest00000   # made up: the server must refuse it

f_voice() {
  open_device "Bedroom TV" || { fail "cannot open Bedroom TV"; return 1; }
  scroll_to "Sinric Pro device ID.*" || { fail "no Sinric Pro device ID box"; return 1; }
  POS="$(ui after "$CUR" "Sinric Pro device ID.*" "@EditText")"
  clear_and_type "$SINRIC_DEVICE"; hide_keyboard
  scroll_tap "^Save$" || { fail "no Save button"; return 1; }
  wait_for "Devices" 10 || { fail "Save did not go back to the home screen"; return 1; }

  scroll_tap "Set up voice control" || { fail "no voice control button"; return 1; }
  wait_for "Sinric Pro App Key" 15 || { fail "the voice control page did not open"; return 1; }
  sleep 1
  shot voice-page
  title_is "Voice control" || fail "the title bar does not say Voice control"
  local k; k="$(ime_shown)"; log "keyboard on the voice control page: $k"
  [ "$k" = "false" ] || fail "the keyboard is not closed on the voice control page (state: $k)"
  ui has "$CUR" "Status: Off.*" || fail "the status is not Off before the link is on"

  POS="$(ui after "$CUR" "Sinric Pro App Key" "@EditText")" || { fail "no App Key box"; return 1; }
  clear_and_type "$SINRIC_KEY"
  k="$(ime_shown)"; [ "$k" = "true" ] || fail "the keyboard check cannot see the keyboard (state after typing: $k)"
  hide_keyboard
  dump; POS="$(ui after "$CUR" "Sinric Pro App Secret" "@EditText")" || { fail "no App Secret box"; return 1; }
  clear_and_type "emutest-made-up-secret"; hide_keyboard
  scroll_tap "Save keys" || { fail "no Save keys button"; return 1; }
  scroll_tap "Stay connected.*" || { fail "no Stay connected switch"; return 1; }
  sleep 2
  if [ "$SDK" -ge 33 ]; then
    if wait_for "(allow)" 10; then adb shell input tap $POS; sleep 1; else log "no notification permission question"; fi
  fi
  local pid0; pid0="$(app_pid)"; log "app process: $pid0"
  local i status
  for i in 1 2 3 4 5 6 7; do
    dump voice
    status="$(ui attr "$CUR" "Status:.*" text | head -n 1)"
    log "after $(( (i - 1) * 10 ))s: ${status//$'\n'/ | } (process $(app_pid))"
    [ $i -lt 7 ] && sleep 10
  done
  shot voice-after-60s
  [ "$(app_pid)" = "$pid0" ] || fail "the app process changed or died during the 60 seconds"
  # Saving the keys again restarts the link while it is up. Before the fix this closed the socket on
  # the main thread and the app crashed (NetworkOnMainThreadException).
  scroll_tap "Save keys" || fail "no Save keys button the second time"
  sleep 5
  [ "$(app_pid)" = "$pid0" ] || fail "the app process died after saving the keys while connected"
  in_front || fail "the voice control page is not in front after saving the keys again"
  in_front || fail "the voice control page is not in front after 60 seconds"
  log "voice link status lines in logcat:"; grep -E "OpenIR.*status:|connection ended" "$OUT/logcat.txt" | tail -n 20
  grep -qE "OpenIR.*status: Connecting" "$OUT/logcat.txt" || fail "the link never tried to connect"
  grep -qE "OpenIR.*status: (Reconnecting|Connected)" "$OUT/logcat.txt" || fail "no Reconnecting or Connected status after 60 seconds"
  grep -qE "OpenIR.*status: Not set up" "$OUT/logcat.txt" && fail "the link said 'Not set up' with keys and a device ID saved"
  return $((1 - FLOW_OK))
}

# Rotates and backgrounds the app on one page and checks the page is the same afterwards.
turn_and_return() {
  local expect="$1" tag="$2"
  rotate 1
  wait_for "$expect" 15 || fail "$tag: '$expect' missing in landscape"
  shot "$tag-landscape"
  read -r w h < <(ui size "$CUR"); [ "$w" -gt "$h" ] || log "note: the screen did not turn ($w x $h)"
  rotate 0
  wait_for "$expect" 15 || fail "$tag: '$expect' missing after turning back"
  go_home; sleep 2; launch
  wait_for "$expect" 15 || fail "$tag: '$expect' missing after coming back from the home screen"
  in_front || fail "$tag: the app is not in front"
}

f_rotate() {
  home_screen || return 1
  turn_and_return "Devices" home
  open_device "Sample TV" || { fail "cannot open Sample TV"; return 1; }
  turn_and_return "Buttons" device
  title_is "Sample TV" || fail "the device page title changed after turning"
  home_screen && scroll_tap "Set up voice control" && wait_for "Sinric Pro App Key" 10 || { fail "cannot open voice control"; return 1; }
  turn_and_return "Sinric Pro App Key" voice
  [ "$(ime_shown)" = "false" ] || fail "the keyboard opened on the voice control page after turning"
  return $((1 - FLOW_OK))
}

f_restart() {
  adb shell am force-stop "$PKG"; sleep 2
  launch
  wait_for "Devices" 20 || { fail "the app did not start again"; return 1; }
  shot after-force-stop
  local n; for n in "Bedroom TV" "Sample TV" "Télé salon" "New device"; do
    scroll_to "$n" || fail "$n is gone after a force stop"
  done
  home_screen; scroll_tap "Set up voice control" && wait_for "Sinric Pro App Key" 10 || { fail "cannot open voice control"; return 1; }
  shot voice-after-force-stop
  [ "$(ui attr "$CUR" "Stay connected.*" checked)" = "true" ] || fail "Stay connected is off after a force stop"
  local key; key="$(ui attr "$CUR" "$SINRIC_KEY" text)"
  [ "$key" = "$SINRIC_KEY" ] || fail "the App Key is not kept after a force stop"
  ui has "$CUR" ".*Devices with a Sinric Pro ID: 1 of 4.*" || fail "the device ID count is wrong after a force stop"
  return $((1 - FLOW_OK))
}

f_delete() {
  open_device "Bedroom TV" || { fail "cannot open Bedroom TV"; return 1; }
  scroll_tap "Delete this device" || { fail "no delete button"; return 1; }
  wait_for "Delete Bedroom TV and all its buttons\?" 10 || { fail "no delete question"; return 1; }
  tap_on "Delete" 5 || { fail "no Delete in the question"; return 1; }
  wait_for "Devices" 10 || { fail "did not go back to the home screen"; return 1; }
  shot after-delete
  ui has "$CUR" "Bedroom TV" && fail "Bedroom TV is still listed"
  local line; line="$(shortcut_line)"; log "dumpsys shortcut: $line"
  if [ -n "$line" ]; then shortcut_flag "$line" 0x40 || fail "the pinned shortcut was not disabled"
  else log "no pinned shortcut to check"; fi
  # The voice switch off: the service stops and the status says Off.
  scroll_tap "Set up voice control" && wait_for "Stay connected.*" 10 || { fail "cannot open voice control"; return 1; }
  adb shell input tap $POS; sleep 3
  dump; ui has "$CUR" "Status: Off.*" || fail "the status is not Off after switching the link off"
  return $((1 - FLOW_OK))
}

f_uninstall() {
  local r; r="$(adb uninstall "$PKG" 2>&1 | tr -d '\r')"; log "uninstall: $r"
  echo "$r" | grep -q "Success" || fail "uninstall did not succeed"
  sh pm list packages | grep -qx "package:$PKG" && fail "the package is still installed"
  return $((1 - FLOW_OK))
}

# ------------------------------------------------------------------ run

adb wait-for-device
SDK="$(sh getprop ro.build.version.sdk)"
log "device: Android $(sh getprop ro.build.version.release) (API $SDK), $(sh getprop ro.product.model)"
adb logcat -c 2>/dev/null || true
adb logcat -v time > "$OUT/logcat.txt" 2>&1 &
LOGCAT=$!
trap 'kill $LOGCAT 2>/dev/null' EXIT
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb shell input keyevent 82
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
rotate 0

adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r -g "$HELPER" | tr -d '\r' || true
log "install the app: $(adb install "$APK" 2>&1 | tr -d '\r' | tail -n 1)"
sh pm list packages | grep -qx "package:$PKG" || { log "the app did not install"; exit 1; }
go_home

flow "First launch (no IR blaster)" f_first_launch
flow "Add a device, keyboard closed on its page" f_add_device
flow "Add buttons by typing codes, good and bad" f_codes
flow "Press a button" f_press
flow "Pin the power shortcut" f_shortcut_pin
flow "Rename a device: title bar and shortcut label" f_rename
flow "Home screen Power button" f_main_power
flow "Tap the pinned shortcut" f_shortcut_tap
flow "Import .ir files (plain, accented name, no name)" f_import
flow "Export .ir files" f_export
flow "Voice control page and link for 60 seconds" f_voice
flow "Rotate and background each page" f_rotate
flow "Force stop and start again" f_restart
flow "Delete a device, switch the link off" f_delete
flow "Uninstall" f_uninstall
adb uninstall "$HPKG" >/dev/null 2>&1 || true

sleep 1
kill $LOGCAT 2>/dev/null
{
  echo "Android $(sh getprop ro.build.version.release 2>/dev/null) (API $SDK)"
  printf '%s\n' "${RESULTS[@]}"
  echo "Crash and ANR lines in logcat:"
  crashes | sed 's/^/  /'
} > "$OUT/summary.txt"
echo; echo "===== Summary"; cat "$OUT/summary.txt"
grep -q "^FAIL" "$OUT/summary.txt" && exit 1
exit 0
