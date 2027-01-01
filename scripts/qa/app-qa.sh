#!/usr/bin/env bash
# Drives Yarn on a running emulator with adb: finds a book at LibriVox and plays it, pastes an address of
# the Internet Archive, signs in to a real Audiobookshelf and a real Jellyfin, plays from both, and asks them where the
# person is. Usage: app-qa.sh <apk> <output dir> <phone> [youtube|rest]. Exits 1 if any step failed, or the app crashed or hung.
# The servers are those of servers.py; the emulator reaches the machine it runs on at 10.0.2.2.
set -u
APK=$1
OUT=$2
PHONE=${3:-pixel_6}
# YouTube has a run of its own, so that its outcome is there soon.
PART=${4:-all}
PKG=io.github.l0gic0l.materialaudiobook
CODE=com.l0gic0l.materialaudiobook
. "$(dirname "$0")/lib.sh"

# Writes $2 into the field $1, and looks whether it arrived: a busy emulator can lose the last letters. That is said, with what
# Android has to say about it, and tried again. Right after its start an emulator can be busy with itself for minutes, so each
# try waits longer. Losing them four times is a failure.
type_in() {
  local try i
  tap "$1" --contains || return 1
  for try in 1 2 3 4; do
    adb shell input text "${2// /%s}"
    sleep 1
    [ "$1" = Password ] && return 0 # Shown as dots.
    for i in 1 2 3 4 5; do dump; find_node "$2" --contains >/dev/null && return 0; sleep 1; done
    log "not all of '$2' arrived (try $try)"
    grep -iE "dropping event|dropped event|stale|input dispatching timed out" "$OUT/logcat.txt" | tail -n 5 | sed 's/^/     /'
    adb shell input keyevent 123 # To the end, and then away with it.
    adb shell input keyevent $(printf '67 %.0s' $(seq 1 ${#2}))
    sleep $((try * 15))
  done
  picture "fail-$FAILS"
  fail "'$2' could not be written"
  return 1
}
# Shares an address with the app, as a browser does.
share() { adb shell am start -a android.intent.action.SEND -t text/plain -n "$PKG/$CODE.MainActivity" --es android.intent.extra.TEXT "$1" >/dev/null; sleep 2; }
scroll_up() { for _ in 1 2 3; do adb shell input swipe $((W / 2)) $((H * 4 / 10)) $((W / 2)) $((H * 8 / 10)) 300; done; sleep 1.5; }
# For what a small screen shows only further down; the page is at its top again afterwards.
below() { scroll_to "$@"; expect "$@"; scroll_up; }
# Presses the big button on the page of a book: "Listen", or "Continue" once it was begun. On a small screen it lies further
# down, under the small player, where only the tab "Listen" is in sight. That one is not meant.
listen() {
  local at word
  for _ in $(seq 1 8); do
    alive
    dump
    for word in Continue Listen; do
      at=$(find_node "$word" --top) || continue
      [ "${at#* }" -lt $((H * 74 / 100)) ] || continue
      adb shell input tap $at
      log "tap '$word' at $at"
      sleep 1.5
      return 0
    done
    adb shell input swipe $((W / 2)) $((H * 6 / 10)) $((W / 2)) $((H * 4 / 10)) 400
    sleep 1.5
  done
  picture "fail-$FAILS"
  fail "no button to listen with"
  return 1
}
pause() { adb shell input keyevent 127; sleep 3; }
# Whether there is sound, by what the app tells Android.
plays() {
  for _ in $(seq 1 40); do
    alive
    if adb shell dumpsys media_session | tr -d '\r' | grep -A 40 "$PKG" | grep -qE "state=PLAYING|state=3,"; then log "ok: $1 plays"; return 0; fi
    sleep 1
  done
  adb shell dumpsys media_session >"$OUT/media-$FAILS.txt"
  picture "fail-$FAILS"
  fail "$1 does not play"
}
# Adds the server $1 at port $2, plays Emma from it for a while, and asks it for the place.
server() {
  local kind=$1 port=$2 name=$3 at
  tap "Library"
  tap "Add a book"
  # Android 8 gives the field for a link the focus, and its keyboard covers what is below.
  dump; find_node "Server" >/dev/null || back
  tap "Server"
  tap "$kind"
  type_in "Address, such as" "10.0.2.2:$port"
  type_in "Name" "sir"
  back # The keyboard goes, not the page.
  type_in "Password" "tea and biscuits"
  back
  shot "$name-form"
  tap "Connect"
  sleep 4
  tap "Discover"
  tap "$kind"
  expect "Emma" --contains
  shot "$name-books"
  tap "Emma" --contains
  # The page of the book is there before what is in it. "Listen" is a tab as well.
  below "Download"
  listen
  plays "Emma from $kind"
  sleep 20
  shot "$name-player"
  pause
  at=$(python3 "$HERE/servers.py" place "$name")
  if python3 -c "import sys; sys.exit(not 10 < float('$at') < 120)"; then log "ok: $kind knows the place, $at s"; else fail "$kind has the place at '$at' s"; fi
  tap "Close the player"
  back
  back
}

# What the app wrote down about YouTube.
youtube_log() { adb logcat -d -s YouTube:V ExoPlayerImplInternal:E | tail -n 40 | sed 's/^/     /'; }
# Presses Listen on the page of a video and waits until its sound has run for a while. YouTube turns some machines away,
# those of GitHub among them. That is said as it is, and is no failure of the app.
video() {
  local at=""
  for _ in $(seq 1 60); do
    dump
    find_node "Download" >/dev/null && break
    if find_node "wants proof" --contains >/dev/null; then log "BLOCKED: YouTube gives out no video to this machine ($1)"; youtube_log; return 1; fi
    sleep 2
  done
  listen
  for _ in $(seq 1 90); do
    dump
    if find_node "wants proof" --contains >/dev/null || find_node "refuses the sound" --contains >/dev/null || find_node "does not give out this video" --contains >/dev/null; then log "BLOCKED: YouTube refuses the sound ($1)"; youtube_log; shot "youtube-refused"; tap "Close the player"; return 1; fi
    adb shell dumpsys media_session | tr -d '\r' | grep -A 40 "$PKG" | grep -qE "state=PLAYING|state=3," && break
    sleep 1
  done
  sleep 20
  shot "$2"
  pause
  at=$(adb shell dumpsys media_session | tr -d '\r' | grep -A 40 "$PKG" | grep -oE " position=[0-9]+" | head -n 1 | grep -oE "[0-9]+")
  youtube_log
  if [ "${at:-0}" -gt 10000 ]; then log "ok: $1 plays, and is at $at ms"; else fail "$1 does not play, and is at '$at' ms"; fi
  tap "Close the player"
}

# Searches YouTube and plays what it finds first, then plays and downloads a film under Creative Commons, whose link is pasted.
youtube() {
  local answer=""
  tap "Discover"
  tap "YouTube"
  find_node "Clear" >/dev/null && tap "Clear"
  for _ in $(seq 1 60); do
    dump
    if find_node "LibriVox Audiobooks" --contains >/dev/null; then answer=yes; break; fi
    find_node "wants proof" --contains >/dev/null && break
    sleep 2
  done
  shot youtube
  if [ -z "$answer" ]; then
    if find_node "wants proof" --contains >/dev/null; then log "BLOCKED: YouTube turns this machine away"; else fail "no answer from YouTube"; fi
    youtube_log
    return
  fi
  log "ok: YouTube suggests readings"
  tap "LibriVox Audiobooks" --contains
  video "the first reading found" youtube-found
  back
  tap "Creative Commons only"
  sleep 12
  shot youtube-free
  share "https://www.youtube.com/watch?v=aqz-KE-bpKQ"
  tap "Add"
  video "a pasted video" youtube-player || { back; return; }
  expect "Blender" --contains
  tap "Download"
  for _ in $(seq 1 60); do dump && ! find_node "Download" --contains >/dev/null && break; sleep 2; done
  if find_node "Download" --contains >/dev/null; then fail "the download of the video did not end"; else log "ok: the video is downloaded"; fi
  shot youtube-downloaded
  back
}

begin
adb shell am start -n "$PKG/$CODE.MainActivity" >/dev/null
expect "Find your first book"
shot first-start

tap "Browse LibriVox"
if [ "$PART" = youtube ]; then
  youtube
  check_log
  finish
  exit
fi

# LibriVox, live.
type_in "Title, author or subject" "time machine wells"
back
expect "G. Wells" --contains
shot search
tap "The Time Machine" --contains
below "Copy torrent link"
shot book
listen
plays "a book of LibriVox"
sleep 5
shot player
pause
# No speech model is here, and that is said.
tap "Speed: 1" --contains
tap "Same pace in every book"
expect "Yarn needs the speech model" --contains
shot same-pace
back
tap "Close the player"
back

# An address of the Internet Archive.
share "https://archive.org/details/pride_and_prejudice_librivox"
expect "Add"
tap "Add"
below "Copy torrent link"
shot pasted
back

# Books that a computer reads, and podcasts, live.
found() {
  tap "Discover"
  tap "$1"
  sleep 2
  scroll_up
  tap "Clear"
  type_in "Title, author or subject" "$2"
  back
  sleep 5
  scroll_to "$3" --contains
  expect "$3" --contains
  shot "$4"
  tap "$3" --contains
  below "Download"
  shot "$4-book"
  listen
  plays "a book of $1"
  sleep 5
  pause
  tap "Close the player"
  back
}
found "Gutenberg" "moon voyage verne" "Jules Verne" gutenberg
found "Podcasts" "magnus archives" "Rusty Quill" podcasts

server "Audiobookshelf" 13378 audiobookshelf
server "Jellyfin" 8096 jellyfin

# A folder of the person's own for downloads. The files app of the phone asks for it, and looks different on every one.
folder() {
  adb shell mkdir -p /sdcard/Audiobooks
  tap "Settings"
  scroll_to "Downloads and storage"
  tap "Downloads and storage"
  scroll_to "Download folder"
  tap "Download folder"
  # Android's own window moves for a while, and can't be read until it is still.
  sleep 8
  shot folder-picker
  scroll_to "Audiobooks"
  tap "Audiobooks"
  dump
  if find_node "Use this folder" --contains >/dev/null; then tap "Use this folder" --contains; tap "Allow" --contains --bottom; else tap "Select" --contains; fi
  expect "Audiobooks"
  scroll_to "On Wi-Fi only"
  tap "On Wi-Fi only"
  shot folder-set
  # Settings has a page of that name too, and the tab is below it.
  tap "Library" --bottom
  # Without the three cards on top the book is clear of the small player, which has its name too, also on a small screen.
  tap "In hand" --contains
  tap "Emma" --contains
  scroll_to "Download"
  tap "Download"
  # Android 13 and later asks once whether the app may tell about its downloads.
  sleep 2; dump
  if find_node "to send you notifications" --contains >/dev/null; then tap "Allow"; fi
  for _ in $(seq 1 40); do adb shell find /sdcard/Audiobooks -type f | grep -q . && break; sleep 2; done
  sleep 5
  if adb shell find /sdcard/Audiobooks -type f -size +10k | grep -q "Emma"; then log "ok: the download is in the chosen folder"; else fail "nothing is in the chosen folder"; fi
  adb shell find /sdcard/Audiobooks -type f | sed 's/^/     /'
  listen
  plays "the copy in the folder"
  sleep 3
  pause
  tap "Close the player"
  back
}
folder

[ "$PART" = all ] && youtube

tap "Listen"
expect "Continue listening"
shot listen
tap "Library" --contains
# The choice made for the folder above still holds.
tap "All"
expect "In hand" --contains
shot library

# It goes on after Android has ended it.
adb shell am force-stop "$PKG"
adb shell am start -a "$CODE.RESUME" -n "$PKG/$CODE.MainActivity" >/dev/null
plays "the last book, after a restart,"
shot resumed
pause

check_log
finish
