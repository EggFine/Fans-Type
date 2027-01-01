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

# wait_for <description> <command...>: retries for up to 45 seconds. Not everything that is waited for looks at the screen,
# where a dialog of the system may have come up: after a while, dump does, and closes it.
wait_for() {
  local what=$1 end=$((SECONDS + 45)); shift
  while [ $SECONDS -lt $end ]; do
    if "$@"; then return; fi
    sleep 0.5
    [ $SECONDS -lt $((end - 30)) ] || dump > /dev/null || true
  done
  fail "timed out waiting for $what (the field last read '${last_read:-}')"
}

# Prints what is on screen. A slow emulator may cover it with "System UI isn't responding": choose Wait and fail.
# A launcher that hangs is closed instead. It is sent every touch, also the one on Wait, and five seconds later the dialog is back.
dump() {
  local xml title button=aerr_wait at
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || return 1
  xml=$(adb shell cat /sdcard/ui.xml)
  if grep -q 'resource-id="android:id/aerr_wait"' <<< "$xml"; then
    title=$(grep -o '<node[^>]*resource-id="android:id/alertTitle"[^>]*>' <<< "$xml" | sed -E 's/.* text="([^"]*)".*/\1/') || true
    case $title in Quickstep*|Launcher*) button=aerr_close ;; esac
    echo "a system dialog was in the way: $title" >&2
    at=$(grep -o "<node[^>]*resource-id=\"android:id/$button\"[^>]*>" <<< "$xml" | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\].*/\1 \2/') || true
    [ -z "$at" ] || adb shell input tap $((${at% *} + 20)) $((${at#* } + 20))
    return 1
  fi
  echo "$xml"
}
# node [attribute]: the first element with it on screen, by default the text field
node() { dump | grep -o "<node[^>]*${1:-resource-id=\"try_it\"}[^>]*>" | head -1; }
# Emoji are written as &#128512; there
field_text() { node | sed -E 's/.* text="([^"]*)".*/\1/' | perl -CIO -pe 's/&#(\d+);/chr $1/ge'; }
field_is() { last_read=$(field_text) || true; [ "$last_read" = "$1" ]; }
# Reading the screen fails now and then on a busy device, so the position is kept from the attempt that worked
find_field() {
  read -r x1 y1 x2 y2 < <(node "$@" | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/')
}
# Every layout change logs the centre of each key: "key <ACTION> <label> <x> <y>"
key_at() { adb logcat -d -s FansType:D | tr -d '\r' | awk -v a="$1" -v l="${2:-}" '{ for (i = 1; i < NF; i++) if ($i == "key" && $(i+1) == a && (l == "" || $(i+2) == l)) p = $(NF-1) " " $NF } END { print p }'; }
key_known() { [ -n "$(key_at "$1" "${2:-}")" ]; }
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
# press_once <text> <key code>: a key of the connected keyboard, once the field reads the text and the page has the focus. A dialog
# in front of it would get the key. To be used with wait_for, which tries again only while the key has not been pressed.
press_once() {
  field_is "$1" || return 1
  # In one command, as the dialog may come up at any time. Once the key is pressed this counts as done, whatever comes of it.
  adb shell "dumpsys window displays | grep 'mCurrentFocus=.* ${ime%%/*}/' > /dev/null || exit 1; input keyevent $2; exit 0"
}
# How often our own app has not responded so far
hangs() { adb logcat -d -b events -s am_anr | grep -c ",${ime%%/*}," || true; }
expect() { wait_for "the field to read '$1'" field_is "$1"; echo "ok after ${SECONDS}s: $1"; }

adb install -r "$apk" > /dev/null
adb shell setprop log.tag.FansType DEBUG
adb logcat -c
# An emulator counts as having a hardware keyboard, which would keep the one on screen hidden
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell cmd uimode night no > /dev/null
# The system needs a moment to notice a newly installed keyboard
wait_for "the system to accept the keyboard" adb shell ime enable "$ime"
wait_for "the keyboard to be selected" adb shell ime set "$ime"
adb shell am start -W -n "$activity" > /dev/null
wait_for "the settings page" find_field
echo "field at $x1,$y1 $x2,$y2 after ${SECONDS}s"
tap_field() { adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); }
# Without this, the taps meant for the keys would land on the page below
keyboard_shown() {
  local state; state=$(adb shell dumpsys input_method) && [ -n "$state" ] || return 1
  ! grep -q 'mInputShown=' <<< "$state" || grep -q 'mInputShown=true' <<< "$state" || { echo "the keyboard is not there yet" >&2; return 1; }
}
# Found again each time: the page may still have been moving when it was first seen
open_keyboard() { find_field && tap_field && sleep 2 && keyboard_shown && key_known TEXT q; }
wait_for "the keyboard" open_keyboard
sleep 1 # the keyboard slides in

letters() { local i; for ((i = 0; i < ${#1}; i++)); do press TEXT "${1:i:1}"; done; }
shot() { adb exec-out screencap -p > "$out/$1.png"; }
# slide <characters>: a finger along the space bar, to the left when negative
slide() {
  local at x y step start end
  at=$(key_at SPACE); x=${at% *} y=${at#* }
  step=$(($(adb shell wm density | grep -o '[0-9]*' | tail -1) * 10 / 160)) # keyboard_slide_step
  if [ "$1" -lt 0 ]; then step=$((-step)); fi
  start=$((x + step * 5 / 4)) end=$((x + step * 5 / 4 + step * ${1#-} + step / 4))
  # Events within 20 ms of each other make Android guess where the finger is, which can cost a step
  adb shell "input motionevent DOWN $x $y; sleep 0.2; input motionevent MOVE $start $y; sleep 0.2; input motionevent MOVE $end $y; sleep 0.2; input motionevent UP $end $y"
}
# swipe_up <label>: a finger from a key up by most of its height. In one command, or the key would count as held.
swipe_up() {
  local at x y row
  at=$(key_at TEXT "$1"); x=${at% *} y=${at#* }
  row=$(($(key_at TEXT a | cut -d' ' -f2) - $(key_at TEXT q | cut -d' ' -f2)))
  adb shell input swipe "$x" "$y" "$x" $((y - row * 3 / 4)) 200
}
# swipe_to_clear [screenshot]: a finger from Backspace to the left by the width of two and a half letters. With a
# screenshot it takes so long that Backspace repeats.
swipe_to_clear() {
  local at x y to
  at=$(key_at BACKSPACE); x=${at% *} y=${at#* }
  to=$((x - ($(key_at TEXT w | cut -d' ' -f1) - $(key_at TEXT q | cut -d' ' -f1)) * 5 / 2))
  if [ -z "${1:-}" ]; then adb shell input swipe "$x" "$y" "$to" "$y" 200; return; fi
  adb shell "input motionevent DOWN $x $y; sleep 0.2; input motionevent MOVE $to $y"
  sleep 1; shot "$1"
  adb shell input motionevent UP "$to" "$y"
}
raw=$out/screen.raw
# Sets width and height, for pixel <x> <y>
screen() {
  adb exec-out screencap > "$raw"
  [ "$(stat -c %s "$raw")" -gt 1000 ] || { echo "no screenshot yet" >&2; return 1; }
  read -r width height < <(od -An -tu4 -N 8 "$raw")
}
pixel() { od -An -tu1 -j $((16 + 4 * ($2 * width + $1))) -N 3 "$raw"; }
# navigation_bar_is <light|dark>: at the left edge the bar with the navigation buttons has the colour of the keyboard
navigation_bar_is() {
  local y keys bar shade
  screen || return 1
  y=$(key_at TEXT q | cut -d' ' -f2)
  keys=$(pixel 1 "$y") bar=$(pixel 1 $((height - 3)))
  rm "$raw"
  shade=$(awk '{ print ($1 > 128 ? "light" : "dark") }' <<< "$keys")
  [ "$shade" = "$1" ] || { echo "the keyboard is$keys, not $1" >&2; return 1; }
  [ "$keys" = "$bar" ] || { echo "the keyboard is$keys, the bar below it$bar" >&2; return 1; }
}
clear_field() { adb shell input keycombination 113 29 && adb shell input keyevent 67; } # Ctrl+A, Backspace

# Chinese. The dictionary is copied out of the app at the first start; until then letters are typed as they are.
engine_ready() { letters ni; sleep 1; key_known CANDIDATE 0 || { clear_field; return 1; }; }
wait_for "the dictionary" engine_ready
press BACKSPACE; press BACKSPACE
letters niha; press TEXT o
sleep 1; shot pinyin
wait_for "a navigation bar like the keyboard" navigation_bar_is light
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

# The keys of a connected keyboard type Chinese as well, which is where adb's key events go. Shift alone switches to English and back.
adb shell input keyevent 42 37 36 29 43 # nihao
sleep 1; shot hardware
adb shell input keyevent 62
expect "你好"
adb shell input keyevent 59; adb shell input keyevent 42 37; adb shell input keyevent 59
expect "你好ni"
clear_field
# Unless the system is to show the keys all the same, there is only a bar with the candidates then
bar_has_candidates() { local at; at=$(key_at CANDIDATE 0); [ -n "$at" ] && [ "${at#* }" = "$(key_at BAR KEYS | cut -d' ' -f2)" ]; }
if [[ $(adb shell am get-config) = *qwerty* ]]; then
  adb shell settings put secure show_ime_with_hard_keyboard 0; sleep 2
  hung=$(hangs)
  adb shell input keyevent 42 37 36 29 43
  wait_for "the bar for a connected keyboard" key_known BAR KEYS
  sleep 1; shot hardware-bar
  # No focus is shown: the end of the candidates has the colour of the button behind them
  read -r x y <<< "$(key_at BAR KEYS)"
  screen || fail "no screenshot of the bar"
  ends=$(pixel $((x - 56)) $((y - 40))) button=$(pixel $((x - 40)) $((y - 40))); rm "$raw"
  [ "$ends" = "$button" ] || fail "the candidates are$ends, the button behind them$button"
  # PROBE, removed by the next commit: the launcher is stopped until its dialog covers the page
  focus() { adb shell dumpsys window displays | grep mCurrentFocus; }
  if [[ $(adb root) != *cannot* ]]; then
    adb wait-for-device; sleep 2
    echo "probe: launcher pid $(adb shell pidof com.android.launcher3), focus $(focus)"
    adb shell settings put secure anr_show_background 1
    adb shell 'kill -STOP $(pidof com.android.launcher3)'
    adb shell input tap 384 100
    for ((i = 0; i < 40; i++)); do focus | grep -q 'Not Responding' && break; sleep 1; done
    echo "probe: after $i s, focus $(focus)"
    shot probe-dialog
  fi
  wait_for "the candidates in the bar" bar_has_candidates
  wait_for "the page to take the digit 1" press_once "ni hao" 8
  expect "你好"
  echo "probe: pressed, launcher pid $(adb shell pidof com.android.launcher3), focus $(focus)"; adb logcat -d -b events -s am_anr
  [ "$(hangs)" -le "$hung" ] || fail "the keyboard did not respond for a while"
  adb shell settings put secure show_ime_with_hard_keyboard 1; sleep 2
  wait_for "the keys on the screen" open_keyboard
  clear_field
fi

# What may follow a word, one after the other, and what a sum comes to
letters jintian; press SPACE
wait_for "what follows a word" key_known NO_SUGGESTIONS
sleep 1; shot suggestions
press CANDIDATE 0; sleep 1
followed=$(field_text)
[[ $followed = 今天?* ]] || fail "nothing follows 今天 (reads '$followed')"
clear_field
press SYMBOLS; wait_for "the signs" key_known TEXT +
press TEXT 6; press TEXT +; press TEXT 7; press LETTERS; sleep 1
hold 1 TEXT j; sleep 1
press CANDIDATE 0
expect "6+7=13"
clear_field

# All candidates: one far beyond the row above the keys, and the keys are back once it is chosen
letters shi; sleep 1; press EXPAND
wait_for "the panel with all candidates" key_known PANEL 20
sleep 1; shot panel
press PANEL 20; sleep 1
chosen=$(field_text)
[ -n "$chosen" ] && [ "$chosen" != shi ] || fail "nothing was chosen in the panel (reads '$chosen')"
letters nihao; press SPACE
expect "${chosen}你好"
clear_field

# Emoji, from the button above the keys
press TOOL EMOJI
wait_for "the emoji" key_known EMOJI 3
sleep 1; shot emoji
press EMOJI 0; press EMOJI 1
# The same button leads to the faces made of letters
press PAGE KAOMOJI
wait_for "the faces" key_known FACE 3
sleep 1; shot kaomoji
press FACE 0; press KEYS; sleep 1
letters nihao; press SPACE
expect "😀😃(^_^)你好"
clear_field

# Signs that are not on the keys. The cursor ends up between those of a pair, and they stay on screen for the next one.
press TOOL SIGNS
wait_for "the signs" key_known SIGN 13
sleep 1; shot signs
press SIGN 13; press SIGN 0; press KEYS; sleep 1
letters nihao; press SPACE
expect "（，你好）"
clear_field
press SYMBOLS; sleep 1; press SIGNS; sleep 1; press KEYS; press LETTERS; sleep 1

# The cursor and the clipboard without touching the text: the first word goes to the end
letters nihao; press SPACE; letters shijie; press SPACE
sleep 1; press NO_SUGGESTIONS # what follows 世界 is in the place of the buttons
sleep 1; press TOOL EDITING
wait_for "the arrows" key_known EDIT CUT
sleep 1; shot editing
press EDIT LEFT; press EDIT LEFT; press EDIT SELECT; press EDIT LEFT; press EDIT LEFT; press EDIT CUT
expect "世界"
press EDIT TEXT_END; press EDIT PASTE; press KEYS
expect "世界你好"
clear_field

# What is copied is kept once the user has turned that on, and can be pasted again
press TOOL CLIPBOARD; sleep 1; shot clips-off
press CLIPS_ON; press KEYS; sleep 1
letters shijie; press SPACE
adb shell input keycombination 113 29; adb shell input keycombination 113 31; clear_field # Ctrl+A, Ctrl+C
sleep 1; press NO_SUGGESTIONS # the text is on offer above the keys as well
sleep 1; press TOOL CLIPBOARD
wait_for "the copied text" key_known CLIP 0
sleep 1; shot clips
press CLIP 0
expect "世界"
clear_field

# A longer one can be taken apart, to type only some of its words
letters nihao; press SPACE; letters shijie; press SPACE; letters nihao; press SPACE
adb shell input keycombination 113 29; adb shell input keycombination 113 31; clear_field # Ctrl+A, Ctrl+C
sleep 1; press NO_SUGGESTIONS
sleep 1; press TOOL CLIPBOARD
wait_for "the button for its words" key_known SPLIT 0
sleep 1; press SPLIT 0
wait_for "the words" key_known WORD 1
sleep 1; press WORD 1; sleep 1; shot clip-words
press WORDS TYPE
expect "世界"
clear_field

# Everything else is behind the first button. A switch there works at once.
press TOOL MORE
wait_for "the other functions" key_known BOX TRADITIONAL
sleep 1; shot more
press BOX TRADITIONAL; press KEYS; sleep 1
letters hanyu; press SPACE
expect "漢語"
clear_field
sleep 1; press TOOL MORE; sleep 1; press BOX TRADITIONAL; press KEYS; sleep 1

# The date of today, in the second of its ways of writing: the first candidate is a word
letters rq; sleep 1; shot date
press CANDIDATE 2
expect "$(adb shell date +%Y-%m-%d | tr -d '\r')"
clear_field

# A character by its parts
letters uniuniuniu; press SPACE
expect "犇"
clear_field

# Held keys finish the word and offer more symbols than fit on the keys
letters ni; hold 0 TEXT ,
hold 0 TEXT q; press TEXT .
hold 1 TEXT k held
expect "你、1.《"
clear_field

# Sliding up on a key types the sign in its corner
letters ni; swipe_up q; swipe_up k
expect "你1（"
# Sliding from Backspace to the left clears the text, together with what Backspace has deleted by then, and all of it can come back
swipe_to_clear clearing
wait_for "the offer to restore the text" key_known RESTORE
no_text() { local text; text=$(field_text) && [[ $text != *你* ]]; }
wait_for "the text to be cleared" no_text
shot cleared
press RESTORE
expect "你1（"
swipe_to_clear; letters ni; press SPACE
expect "你"
# What is being composed goes alone
letters hao; swipe_to_clear
expect "你"
clear_field

# Fuzzy sounds are turned on in the settings and work at once
press SWITCH_LANGUAGE # or what adb types into the fields there would become Chinese
adb shell input keyevent 4; sleep 1 # hides the keyboard
swipe_page() { adb shell input swipe 300 "$1" 300 "$2" 300; sleep 1; }
on_screen() { [ -n "$(node "$1")" ]; }
# reach [attribute]: scrolls down until the element with it is there, clear of the navigation bar, which the page goes behind
bar_top=$(($(adb shell wm size | grep -o '[0-9]*' | tail -1) - $(adb shell wm density | grep -o '[0-9]*' | tail -1) * 48 / 160))
reach() { find_field "$@" && [ $(((y1 + y2) / 2)) -lt $((bar_top - 10)) ] || { swipe_page 1000 600; return 1; }; }
tap_on() {
  reach "$1" || return 1
  adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2)); sleep 1
}
# open_page <title>: from the first page to the top of the one that the row with this title leads to
is_open() {
  local xml; xml=$(dump) || return 1
  if ! grep -q 'resource-id="first_page"' <<< "$xml" && grep -q "text=\"$1\"" <<< "$xml"; then return; fi
  tap_on "text=\"$1\""; return 1
}
open_page() { wait_for "the page $1" is_open "$1"; swipe_page 500 1100; swipe_page 500 1100; }
# Back from the pages below it. An open keyboard is closed first.
to_first_page() {
  local xml
  xml=$(dump) && [ -n "$xml" ] || return 1 # nothing was read, and Back would leave the app if this is the first page already
  ! grep -q 'resource-id="first_page"' <<< "$xml" || return 0
  adb shell input keyevent 4; sleep 1
  return 1
}
shot home
# The pages below the first one move with the finger as well
row_y() { find_field 'text="Chinese typing"' && [ -n "$y1" ] && echo "$y1"; }
moves_up() {
  local before after
  swipe_page 500 1100
  before=$(row_y) || return 1
  swipe_page 1000 700
  after=$(row_y) || { on_screen 'resource-id="page"'; return; } # out of sight above
  [ "$after" -lt "$before" ] || { echo "the page stays at $before" >&2; return 1; }
}
open_page "Typing"
wait_for "the page to move" moves_up
echo "ok after ${SECONDS}s: the page below the first one scrolls"
swipe_page 500 1100
wait_for "the row for fuzzy sounds" tap_on 'text="Fuzzy Pinyin"'
turn_on_fuzzy() { on_screen 'checked="true"' || { tap_on 'text="z c s = zh ch sh"' && on_screen 'checked="true"'; }; }
wait_for "the switch for fuzzy sounds" turn_on_fuzzy
shot fuzzy
wait_for "the first page" to_first_page
# A phrase of the user's own, for a few letters. %s stands for a space.
open_page "Clipboard and phrases"
wait_for "the row for phrases" tap_on 'text="Phrase shortcuts"'
phrase_dialog() { on_screen 'resource-id="phrase_text"' || { tap_on 'text="Add a phrase"'; return 1; }; }
wait_for "the dialog for a phrase" phrase_dialog
# fill <field> <text>: types it unless it is there already
fill() {
  if on_screen "text=\"${2//%s/ }\"[^>]*resource-id=\"$1\""; then return; fi
  find_field "resource-id=\"$1\"" || return 1
  tap_field; sleep 1; clear_field; adb shell input text "$2"; sleep 1
  return 1
}
wait_for "the phrase" fill phrase_text on%smy%sway
wait_for "its letters" fill phrase_shortcut omw
shot phrase
phrase_kept() {
  local xml; xml=$(dump) || return 1
  if ! grep -q 'resource-id="phrase_text"' <<< "$xml"; then grep -q 'text="omw"' <<< "$xml"; return; fi
  find_field 'text="OK"' && tap_field
  sleep 1; return 1
}
wait_for "the phrase in the list" phrase_kept
wait_for "the first page after the phrases" to_first_page
# The steps to turn the keyboard on may still stand above the field, and push it off the screen.
back_to_field() { to_first_page || return 1; swipe_page 500 1100; { reach || reach || reach; } && open_keyboard; }
wait_for "the keyboard after the settings" back_to_field
press SWITCH_LANGUAGE
# The engine starts again when the switch changes; until then letters are typed as they are
fuzzy_works() { letters zongguo; sleep 1; press SPACE; sleep 1; field_is "中国" || { clear_field; return 1; }; }
wait_for "zongguo to become 中国" fuzzy_works
echo "ok after ${SECONDS}s: fuzzy sounds"
clear_field
letters omw; press SPACE
expect "on my way"
letters nihao; press SPACE
expect "on my way你好"
clear_field

# Traditional characters, turned on in the settings and off again
adb shell input keyevent 4; sleep 1
open_page "Typing"
wait_for "the switch for traditional characters" tap_on 'text="Traditional characters"'
shot traditional-switch
wait_for "the switch for gliding" tap_on 'text="Glide typing in English"'
# Together with the spaces around letters and digits
wait_for "the switch for spaces" tap_on 'text="Space between Chinese and English"'
wait_for "the keyboard for traditional characters" back_to_field
letters toufa; sleep 1; shot traditional; press SPACE
swipe_up q; letters toufa; press SPACE
expect "頭髮 1 頭髮"
clear_field
# A finger that slides over the letters of an English word. In one command, or the first key would count as held.
press SWITCH_LANGUAGE; sleep 1
# shellcheck disable=SC2046
adb shell input swipe $(key_at TEXT t) $(key_at TEXT o) 400
expect "to "
sleep 1; shot glide
press BACKSPACE; press TEXT x # the whole word is gone at once
expect "x"
press SWITCH_LANGUAGE; clear_field
adb shell input keyevent 4; sleep 1
open_page "Typing"
wait_for "the switch for traditional characters again" tap_on 'text="Traditional characters"'
wait_for "the switch for gliding again" tap_on 'text="Glide typing in English"'
wait_for "the switch for spaces again" tap_on 'text="Space between Chinese and English"'
wait_for "the keyboard for simplified characters" back_to_field
letters toufa; press SPACE; swipe_up q
expect "头发1"
clear_field

# Statistics, turned on, with something typed, and off again
adb shell input keyevent 4; sleep 1
open_page "Typing statistics"
wait_for "the switch for statistics" tap_on 'text="Count what I type"'
wait_for "the keyboard that counts" back_to_field
letters nihao; press SPACE
expect "你好"
clear_field
adb shell input keyevent 4; sleep 1 # only now they are stored
open_page "Typing statistics"
wait_for "the numbers" reach 'text="In total"'
shot statistics
swipe_page 500 1100; swipe_page 500 1100
wait_for "the switch for statistics again" tap_on 'text="Count what I type"'
wait_for "the keyboard after the statistics" back_to_field
echo "ok after ${SECONDS}s: traditional characters"

# Another way of spelling, chosen in the settings. The engine starts again for it.
choose_spelling() { on_screen "text=\"$1\"" || tap_on 'text="Chinese typing"'; find_field "text=\"$1\"" && tap_on "text=\"$1\""; }
# spells <letters> <word>
spells() { letters "$1"; sleep 1; press SPACE; sleep 1; field_is "$2" || { clear_field; return 1; }; }
adb shell input keyevent 4; sleep 1
open_page "Typing"
wait_for "double Pinyin" choose_spelling "Double: Xiaohe"
wait_for "the keyboard for double Pinyin" back_to_field
wait_for "vsgo to become 中国" spells vsgo 中国
letters nihc; sleep 1; shot double
press CANDIDATE 0
expect "中国你好"
clear_field
echo "ok after ${SECONDS}s: double Pinyin"

# A scheme of one's own, which begins as the one before. The engine makes the index for it on the phone.
choose_own() {
  on_screen 'text="My double Pinyin"' && return
  on_screen 'text="Double: Sogou"' || tap_on 'text="Chinese typing"'
  find_field 'text="Double: Sogou"' && { adb shell input swipe "$x1" "$y1" "$x1" $((y1 - 500)) 300; sleep 1; } # further down in the list
  find_field 'text="Double: my own"' && tap_on 'text="Double: my own"'
  return 1
}
adb shell input keyevent 4; sleep 1
open_page "Typing"
wait_for "the scheme of one's own" choose_own
wait_for "the keyboard for it" back_to_field
wait_for "vsgo to become 中国 in it" spells vsgo 中国
clear_field
echo "ok after ${SECONDS}s: own double Pinyin"

# Nine keys, first as they are and then with the syllables picked at the left
nine() { local key; for key in "$@"; do press NINE "$key"; done; }
nine_works() { nine MNO GHI GHI ABC MNO; sleep 1; press SPACE; sleep 1; field_is "你好" || { clear_field; return 1; }; }
adb shell input keyevent 4; sleep 1
open_page "Typing"
wait_for "nine keys" choose_spelling "Nine keys"
wait_for "the keyboard with nine keys" back_to_field
wait_for "MNO GHI GHI ABC MNO to become 你好" nine_works
nine MNO GHI GHI ABC MNO
wait_for "ni to choose" key_known READ ni
sleep 1; shot nine
press READ ni
wait_for "hao to choose" key_known READ hao
press READ hao; sleep 1; press SPACE
expect "你好你好"
nine WXYZ; press CLEAR; nine MNO GHI; press ENTER
expect "你好你好ni"
press DIGITS; wait_for "the digits" key_known TEXT 7
press TEXT 7; press SYMBOLS; sleep 1; press READING .
expect "你好你好ni7."
press SWITCH_LANGUAGE; letters ok; press SWITCH_LANGUAGE
expect "你好你好ni7.ok"
nine GHI DEF JKL JKL MNO; sleep 1; shot nine-english; press CANDIDATE 1 # behind the Chinese for the first keys
expect "你好你好ni7.okhello"
adb shell input keyevent 43 39 66 # ok and Enter on a connected keyboard, which has the letters themselves
expect "你好你好ni7.okhellook"
echo "ok after ${SECONDS}s: nine keys"
clear_field

# Fourteen keys, which are otherwise like nine
fourteen_works() { nine BN UI GH AS OP; sleep 1; press SPACE; sleep 1; field_is "你好" || { clear_field; return 1; }; }
adb shell input keyevent 4; sleep 1
open_page "Typing"
wait_for "fourteen keys" choose_spelling "Fourteen keys"
wait_for "the keyboard with fourteen keys" back_to_field
wait_for "BN UI GH AS OP to become 你好" fourteen_works
nine BN UI GH AS OP; sleep 1; shot fourteen; press ENTER
expect "你好nihao"
echo "ok after ${SECONDS}s: fourteen keys"
clear_field

# Strokes have keys of their own
strokes_work() { press TEXT 一; press TEXT 丨; sleep 1; press SPACE; sleep 1; field_is "十" || { clear_field; return 1; }; }
adb shell input keyevent 4; sleep 1
open_page "Typing"
list_x=$(($(adb shell wm size | grep -o '[0-9]*' | tail -2 | head -1) * 7 / 10)) # the list opens at the right
choose_below() { choose_spelling "$1" || { adb shell input swipe $list_x 1000 $list_x 600 300; sleep 1; return 1; }; }
wait_for "strokes" choose_below "Strokes"
wait_for "the keyboard for strokes" back_to_field
wait_for "一丨 to become 十" strokes_work
shot strokes
echo "ok after ${SECONDS}s: strokes"
clear_field
adb shell input keyevent 4; sleep 1
open_page "Typing"
wait_for "full Pinyin" choose_spelling "Full Pinyin"
wait_for "the keyboard for full Pinyin" back_to_field
wait_for "zhongguo to become 中国" spells zhongguo 中国
clear_field

# One-handed: the keys move to one side, and the button beside them brings the full width back
key_x() { key_at TEXT p | cut -d' ' -f1; }
keys_at_the_left() { [ "$(key_x)" -lt "$1" ]; }
turn_on_left() { on_screen 'text="One hand, left"' || tap_on 'text="Arrangement of the keys"'; find_field 'text="One hand, left"' && tap_on 'text="One hand, left"'; }
full=$(key_x)
adb shell input keyevent 4; sleep 1
open_page "Appearance"
wait_for "the switch for one hand" turn_on_left
wait_for "the keyboard for one hand" back_to_field
wait_for "the keys to move to the left" keys_at_the_left $((full - 40))
letters nihao; sleep 1; shot onehanded; press CANDIDATE 0
expect "你好"
press FULL_WIDTH
wait_for "the keys to use the full width" eval '[ "$(key_x)" = "$full" ]'
clear_field

# Floating: smaller, wherever the handle is dragged to, until the button at the right of the handle docks it again
key_y() { key_at TEXT p | cut -d' ' -f2; }
keys_above() { [ "$(key_y)" -lt "$1" ]; }
press TOOL MORE; wait_for "the switch for the floating keyboard" key_known BOX FLOATING; press BOX FLOATING
wait_for "the handle" key_known HANDLE
wait_for "the keys to get narrower" keys_at_the_left $((full - 20))
docked=$(key_y) handle=$(key_at HANDLE)
adb shell input swipe $((${handle% *} - 30)) "${handle#* }" $((${handle% *} - 30)) $((${handle#* } - 200)) 500
wait_for "the keys to move up" keys_above $((docked - 100))
letters nihao; sleep 1; shot floating; press CANDIDATE 0
expect "你好"
clear_field
# The button at the other end of the handle, dragged to the right, makes it smaller
size=$(key_at RESIZE) wide=$(key_x)
adb shell input swipe "${size% *}" "${size#* }" $((${size% *} + 200)) "${size#* }" 500
wait_for "the keys to get smaller" keys_at_the_left $((wide - 25))
letters nihao; sleep 1; shot resized; press CANDIDATE 0
expect "你好"
press DOCK
wait_for "the keys to be docked again" eval '[ "$(key_x)" = "$full" ]'
clear_field

# Sideways the keys are lower, and everything still works. The last of many lines stays in view (see the picture).
for _ in 1 2 3 4 5 6; do letters hang; press SPACE; press ENTER; done
letters zuihou; press SPACE
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
sleep 3; shot turned
clear_field
wait_for "the keyboard sideways" open_keyboard
wait_for "the keys to spread over the longer side" eval '[ "$(key_x)" -gt $((full + 200)) ]'
letters nihao; sleep 1; shot landscape; press CANDIDATE 0
expect "你好"
clear_field
adb shell settings put system user_rotation 0
sleep 3
wait_for "the keyboard upright again" open_keyboard
wait_for "the keys to fit the shorter side" eval '[ "$(key_x)" = "$full" ]'

# What a screen reader finds: every key as a button with a name
keys_have_names() {
  local windows name
  adb shell rm -f /sdcard/windows.xml
  adb shell uiautomator dump --windows /sdcard/windows.xml > /dev/null 2>&1 || return 1
  windows=$(adb shell cat /sdcard/windows.xml)
  for name in q Space Backspace Enter "Switch between Chinese and English"; do
    grep -q "content-desc=\"$name\"" <<< "$windows" || { echo "no key '$name' yet" >&2; return 1; }
  done
}
wait_for "keys with names for a screen reader" keys_have_names
echo "ok after ${SECONDS}s: keys have names"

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
# The system answers a force-stop by going back to its own keyboard, possibly only after ours was selected again. The page
# then begins with the steps to turn ours on, which push the field down.
reopen_keyboard() {
  adb shell ime enable "$ime" > /dev/null && adb shell ime set "$ime" > /dev/null && reach && open_keyboard &&
    [ "$(adb shell settings get secure default_input_method | tr -d '\r')" = "$ime" ]
}
wait_for "the keyboard after a restart" reopen_keyboard
wait_for "the dictionary after a restart" engine_ready
press BACKSPACE; press BACKSPACE
letters shishi; press SPACE
expect "$chosen"
clear_field

# Holding a learned word offers to forget it: it is no longer the first choice
letters shishi; sleep 1
at=$(key_at CANDIDATE 0)
# shellcheck disable=SC2086
adb shell input swipe $at $at 1000
wait_for "the question whether to forget the word" key_known FORGET
sleep 1; shot forget
press FORGET; sleep 1; press SPACE; sleep 1
[ -n "$(field_text)" ] && [ "$(field_text)" != "$chosen" ] || fail "the word is not forgotten (reads '$(field_text)')"
echo "ok after ${SECONDS}s: forgotten"
clear_field

# Another word is fixed to the first place, until that is undone
letters shishi; press SPACE; sleep 1
usual=$(field_text)
clear_field
hold_candidate() {
  local at; at=$(key_at CANDIDATE "$1")
  # shellcheck disable=SC2086
  adb shell input swipe $at $at 1000
}
letters shishi; sleep 1; hold_candidate 2
wait_for "the question whether to fix the word" key_known PIN
sleep 1; shot pin
press PIN; sleep 1; press SPACE; sleep 1
pinned=$(field_text)
[ -n "$pinned" ] && [ "$pinned" != "$usual" ] || fail "another word is not fixed to the first place (reads '$pinned')"
clear_field
letters shishi; sleep 1; hold_candidate 0
wait_for "the question whether to undo that" key_known UNPIN
press UNPIN; sleep 1; press SPACE; sleep 1
[ -n "$(field_text)" ] || fail "no word is typed after undoing that"
echo "ok after ${SECONDS}s: fixed '$pinned' to the first place, and undone"
clear_field

# English, with the rest of a word on offer
press SWITCH_LANGUAGE
letters keyb; sleep 1; shot english
press CANDIDATE 0; press TEXT ,
expect "keyboard,"
clear_field
letters keyb; sleep 1; press CANDIDATE 0; swipe_up m # a question mark
expect "keyboard?"
clear_field
press SHIFT; press TEXT h; press TEXT i; press SPACE; press TEXT x
expect "Hi x"
shot letters
slide -2; press TEXT y
expect "Hiy x"
press BACKSPACE; slide 5 # stops at the end
press BACKSPACE
expect "Hi "
press SYMBOLS
wait_for "the symbols" key_known TEXT 1
press TEXT 1; press TEXT @
expect "Hi 1@"
shot symbols
adb shell cmd uimode night yes > /dev/null
sleep 2
# Where the field was found last may be a button above the keys by now
wait_for "the keyboard in the dark" open_keyboard
press SWITCH_LANGUAGE; letters zhongwen
sleep 1; shot dark
wait_for "a dark navigation bar" navigation_bar_is dark

# The keyboard as the user wants it: other colours and a row of digits. The bar below it takes the new colour as well.
press ENTER; clear_field
adb shell input keyevent 4; sleep 1
open_page "Appearance"
wait_for "the row for colours" tap_on 'text="Colours and background"'
wait_for "a theme" tap_on 'text="Mint"'
sleep 1; shot colours
adb shell input keyevent 4; sleep 1
wait_for "the row for the keys" tap_on 'text="Keys"'
wait_for "the switch for digits" tap_on 'text="Digits above the letters"'
sleep 1; shot keys
wait_for "the page for digits" tap_on 'text="Digits"'
wait_for "what it is for" on_screen 'text="Fields that take only numbers, a phone number or a date bring up this page by themselves."'
shot pads
adb shell input keyevent 4; sleep 1
wait_for "the keyboard with its new keys" back_to_field
wait_for "a row of digits" key_known TEXT 5
press TEXT 5; letters nihao; press SPACE
expect "5你好"
sleep 1; shot diy
wait_for "a navigation bar in the new colour" navigation_bar_is dark

# Whether the last row is above the bar with the navigation buttons. That has none where the first key would be.
last_row_is_free() {
  local x y empty=1
  wait_for "a screenshot" screen
  x=$(($(key_at SYMBOLS | cut -d' ' -f1) / 3)) y=$((height - 24 * $(adb shell wm density | grep -o '[0-9]*' | tail -1) / 160))
  [ "$(pixel 1 "$y")" = "$(pixel "$x" "$y")" ] || empty=0
  rm "$raw"; [ $empty = 1 ]
}
# Also when it comes up for the first time in a new process, which once went wrong now and then
if [[ $(adb root) != *cannot* ]]; then
  adb wait-for-device
  for i in 1 2 3 4 5 6; do
    adb shell "kill -9 \$(pidof com.eggfine.fanstype)"; sleep 1
    adb logcat -c
    adb shell am start -W -n "$activity" > /dev/null
    wait_for "the keyboard of a new process" open_keyboard
    last_row_is_free || { shot covered; fail "the last row is behind the navigation bar, at start $i"; }
  done
  echo "ok after ${SECONDS}s: the last row is above the navigation bar"
fi

# With gestures there are buttons beside the line below the keys, ours or the system's own, but never both
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural > /dev/null
sleep 3 # the page starts again, scrolled away from the field
wait_for "the keyboard above the gesture line" back_to_field
sleep 1; shot gestures
# Plain Android puts its own there. HyperOS does not, and says in a setting of its own that it uses gestures: then the space is ours.
# Only up to Android 14 can plain Android be told to leave it free.
if ! key_known FOOT RIGHT && [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -le 34 ] && [[ $(adb root) != *cannot* ]]; then
  adb wait-for-device
  adb shell setprop persist.sys.ime.can_render_gestural_nav_buttons false
  adb shell settings put global force_fsg_nav_bar 1
  adb shell am force-stop com.eggfine.fanstype
  adb logcat -c
  adb shell am start -W -n "$activity" > /dev/null
  wait_for "the keyboard with free space below it" reopen_keyboard
  wait_for "our buttons below the keys" key_known FOOT RIGHT
  sleep 1; shot footer
fi
if key_known FOOT RIGHT; then
  at=$(key_at FOOT RIGHT); adb logcat -c # the clipboard has been open before
  # shellcheck disable=SC2086
  adb shell input tap $at
  wait_for "the clipboard from below the keys" key_known PAGE CLIPS
  sleep 1; shot footer-clips
  echo "ok after ${SECONDS}s: buttons below the keys"
else
  echo "no buttons of our own below the keys: the system should show its own, see gestures.png"
fi
echo "PASS after ${SECONDS}s"
