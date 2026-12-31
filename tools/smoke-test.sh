#!/usr/bin/env bash
# Installs the debug APK on the connected device, types on the real keyboard and checks what arrives in the text field.
# Usage: tools/smoke-test.sh <apk> <directory for screenshots>
set -euo pipefail
apk=$1 out=$2
ime=com.eggfine.fanstype/.ime.FansTypeService
activity=com.eggfine.fanstype/.settings.SettingsActivity
mkdir -p "$out"

fail() { echo "FAIL: $*" >&2; adb exec-out screencap -p > "$out/failure.png" || true; adb logcat -d -t 400 > "$out/logcat.txt" || true; exit 1; }
trap 'fail "line $LINENO: $BASH_COMMAND"' ERR

# wait_for <description> <command...>: retries for up to 45 seconds
wait_for() {
  local what=$1 end=$((SECONDS + 45)); shift
  while [ $SECONDS -lt $end ]; do if "$@"; then return; fi; sleep 0.5; done
  fail "timed out waiting for $what"
}

# Prints what is on screen. A slow emulator may cover it with "System UI isn't responding": choose Wait and fail.
dump() {
  local xml wait_button
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || return 1
  xml=$(adb shell cat /sdcard/ui.xml)
  wait_button=$(grep -o '<node[^>]*resource-id="android:id/aerr_wait"[^>]*>' <<< "$xml" | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\].*/\1 \2/') || true
  if [ -n "$wait_button" ]; then
    echo "a system dialog was in the way" >&2
    adb shell input tap $((${wait_button% *} + 20)) $((${wait_button#* } + 20))
    return 1
  fi
  echo "$xml"
}
# node [attribute]: the first element with it on screen, by default the text field
node() { dump | grep -o "<node[^>]*${1:-resource-id=\"com.eggfine.fanstype:id/try_it\"}[^>]*>" | head -1; }
field_text() { node | sed -E 's/.* text="([^"]*)".*/\1/'; }
field_is() { [ "$(field_text)" = "$1" ]; }
# Reading the screen fails now and then on a busy device, so the position is kept from the attempt that worked
find_field() {
  read -r x1 y1 x2 y2 < <(node "$@" | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/')
}
# Every layout change logs the centre of each key: "key <ACTION> <label> <x> <y>"
key_at() { adb logcat -d -s FansType:D | tr -d '\r' | awk -v a="$1" -v l="$2" '{ for (i = 1; i < NF; i++) if ($i == "key" && $(i+1) == a && (l == "" || $(i+2) == l)) p = $(NF-1) " " $NF } END { print p }'; }
key_known() { [ -n "$(key_at "$1" "$2")" ]; }
press() {
  local at; at=$(key_at "$1" "${2:-}")
  [ -n "$at" ] || fail "no key $1 ${2:-}"
  # shellcheck disable=SC2086
  adb shell input tap $at
}
# hold <position> <action> <label> [screenshot]: holds a key until it offers its symbols and slides to one of them
popups() { adb logcat -d -s FansType:D | grep -c 'key HELD 0 ' || true; }
popup_opened() { [ "$(popups)" -gt "$1" ]; }
hold() {
  local at before; at=$(key_at "$2" "$3"); before=$(popups)
  [ -n "$at" ] || fail "no key $2 $3"
  # shellcheck disable=SC2086
  adb shell input motionevent DOWN $at
  wait_for "what $3 offers when held" popup_opened "$before"
  at=$(key_at HELD "$1")
  # shellcheck disable=SC2086
  adb shell input motionevent MOVE $at
  if [ -n "${4:-}" ]; then sleep 1; shot "$4"; fi
  # shellcheck disable=SC2086
  adb shell input motionevent UP $at
}
expect() { wait_for "the field to read '$1' (reads '$(field_text || true)')" field_is "$1"; echo "ok after ${SECONDS}s: $1"; }

adb install -r "$apk" > /dev/null
adb shell setprop log.tag.FansType DEBUG
adb logcat -c
# An emulator counts as having a hardware keyboard, which would keep the one on screen hidden
adb shell settings put secure show_ime_with_hard_keyboard 1
# The system needs a moment to notice a newly installed keyboard
wait_for "the system to accept the keyboard" adb shell ime enable "$ime"
wait_for "the keyboard to be selected" adb shell ime set "$ime"
adb shell am start -W -n "$activity" > /dev/null
wait_for "the settings page" find_field
echo "field at $x1,$y1 $x2,$y2 after ${SECONDS}s"
tap_field() { adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); }
# Found again each time: the page may still have been moving when it was first seen
open_keyboard() { find_field && tap_field && sleep 2 && key_known TEXT q; }
wait_for "the keyboard" open_keyboard
sleep 1 # the keyboard slides in

letters() { local i; for ((i = 0; i < ${#1}; i++)); do press TEXT "${1:i:1}"; done; }
shot() { adb exec-out screencap -p > "$out/$1.png"; }
clear_field() { adb shell input keycombination 113 29 && adb shell input keyevent 67; } # Ctrl+A, Backspace

# Chinese. The dictionary is copied out of the app at the first start; until then letters are typed as they are.
engine_ready() { letters ni; sleep 1; key_known CANDIDATE 0 || { clear_field; return 1; }; }
wait_for "the dictionary" engine_ready
press BACKSPACE; press BACKSPACE
letters niha; press TEXT o
sleep 1; shot pinyin
press CANDIDATE 0
expect "你好"
letters shijie; press TEXT ,
expect "你好世界，"
letters ceshi; press ENTER
expect "你好世界，ceshi"
clear_field
# Hidden in the middle of a word, the keyboard leaves the letters and starts afresh
letters ni; sleep 1; adb shell input keyevent 4; sleep 1
wait_for "the keyboard to come back" open_keyboard
letters hao; press SPACE
expect "ni好"
clear_field

# All candidates: one far beyond the row above the keys, and the keys are back once it is chosen
letters shi; sleep 1; press EXPAND
wait_for "the panel with all candidates" key_known PANEL 20
shot panel
press PANEL 20; sleep 1
chosen=$(field_text)
[ -n "$chosen" ] && [ "$chosen" != shi ] || fail "nothing was chosen in the panel (reads '$chosen')"
letters nihao; press SPACE
expect "${chosen}你好"
clear_field

# Held keys finish the word and offer more symbols than fit on the keys
letters ni; hold 0 TEXT ,
hold 0 TEXT q; press TEXT .
hold 1 TEXT k held
expect "你、1.《"
clear_field

# Fuzzy sounds are turned on in the settings and work at once
adb shell input keyevent 4; sleep 1 # hides the keyboard
swipe_page() { adb shell input swipe 300 "$1" 300 "$2" 300; sleep 1; }
turn_on_fuzzy() {
  node 'text="z c s = zh ch sh"' | grep -q 'checked="true"' && return
  swipe_page 900 400
  find_field 'text="z c s = zh ch sh"' && adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)) && sleep 1
  node 'text="z c s = zh ch sh"' | grep -q 'checked="true"'
}
wait_for "the switch for fuzzy sounds" turn_on_fuzzy
shot fuzzy
swipe_page 400 1100; swipe_page 400 1100
wait_for "the keyboard after the settings" open_keyboard
# The engine starts again when the switch changes; until then letters are typed as they are
fuzzy_works() { letters zongguo; sleep 1; press SPACE; sleep 1; field_is "中国" || { clear_field; return 1; }; }
wait_for "zongguo to become 中国" fuzzy_works
echo "ok after ${SECONDS}s: fuzzy sounds"
clear_field

# A chosen word moves to the front and is remembered by a new process
letters shishi; sleep 1; press CANDIDATE 3; sleep 1
chosen=$(field_text)
[ -n "$chosen" ] || fail "nothing was chosen"
letters shishi; press SPACE
expect "$chosen$chosen"
shot learned
press ENTER # closes the word, so that it is written
adb shell am force-stop com.eggfine.fanstype
adb logcat -c
adb shell am start -W -n "$activity" > /dev/null
# The system answers a force-stop by going back to its own keyboard, possibly only after ours was selected again
reopen_keyboard() {
  adb shell ime enable "$ime" > /dev/null && adb shell ime set "$ime" > /dev/null && open_keyboard &&
    [ "$(adb shell settings get secure default_input_method | tr -d '\r')" = "$ime" ]
}
wait_for "the keyboard after a restart" reopen_keyboard
wait_for "the dictionary after a restart" engine_ready
press BACKSPACE; press BACKSPACE
letters shishi; press SPACE
expect "$chosen"
clear_field

# English
press SWITCH_LANGUAGE
press SHIFT; press TEXT h; press TEXT i; press SPACE; press TEXT x
expect "Hi x"
shot letters
press BACKSPACE
expect "Hi "
press SYMBOLS
wait_for "the symbols" key_known TEXT 1
press TEXT 1; press TEXT @
expect "Hi 1@"
shot symbols
adb shell cmd uimode night yes > /dev/null
sleep 2
tap_field
sleep 2
press SWITCH_LANGUAGE; letters zhongwen
sleep 1; shot dark
echo "PASS after ${SECONDS}s"
