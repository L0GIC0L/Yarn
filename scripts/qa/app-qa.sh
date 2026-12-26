#!/usr/bin/env bash
# Drives Material Audiobook on a running emulator with adb: finds a book at LibriVox and plays it, pastes an address of
# the Internet Archive, signs in to a real Audiobookshelf and a real Jellyfin, plays from both, and asks them where the
# person is. Usage: app-qa.sh <apk> <output dir> <phone>. Exits 1 if any step failed, or the app crashed or hung.
# The servers are those of servers.py; the emulator reaches the machine it runs on at 10.0.2.2.
set -u
APK=$1
OUT=$2
PHONE=${3:-pixel_6}
PKG=io.github.l0gic0l.materialaudiobook
CODE=com.l0gic0l.materialaudiobook
. "$(dirname "$0")/lib.sh"

type_in() { tap "$1" --contains && adb shell input text "${2// /%s}" && sleep 1; }
# Shares an address with the app, as a browser does.
share() { adb shell am start -a android.intent.action.SEND -t text/plain -n "$PKG/$CODE.MainActivity" --es android.intent.extra.TEXT "$1" >/dev/null; sleep 2; }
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
  tap "Library" --contains
  tap "Add a book"
  tap "A server"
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
  expect "Jane Austen" --contains
  tap "Listen" --top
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

begin
adb shell am start -n "$PKG/$CODE.MainActivity" >/dev/null
expect "Find your first book"
shot first-start

# LibriVox, live.
tap "Browse LibriVox"
type_in "Title, author or subject" "time machine wells"
back
expect "H. G. Wells" --contains
shot search
tap "The Time Machine" --contains
expect "Copy torrent link"
shot book
tap "Listen" --top
plays "a book of LibriVox"
sleep 5
shot player
pause
tap "Close the player"
back

# An address of the Internet Archive.
share "https://archive.org/details/pride_and_prejudice_librivox"
expect "Add this address"
tap "Add this address"
expect "Copy torrent link"
shot pasted
back

server "Audiobookshelf" 13378 audiobookshelf
server "Jellyfin" 8096 jellyfin

tap "Listen"
expect "Continue listening"
shot listen
tap "Library" --contains
shot library

# It goes on after Android has ended it.
adb shell am force-stop "$PKG"
adb shell am start -a "$CODE.RESUME" -n "$PKG/$CODE.MainActivity" >/dev/null
plays "the last book, after a restart,"
shot resumed
pause

check_log
finish
