#!/usr/bin/env bash
# Signs the release APKs, checks them, and writes the text of the release. For .github/workflows/release.yml.
#   release.sh version                    the version in the build file
#   release.sh sign <in> <out> <key>      <in> holds app-<abi>-release-unsigned.apk for every kind of processor
set -euo pipefail
cd "$(dirname "$0")/.."
# Of the key that signs all apps of this account. Android only installs an update whose certificate is the same.
CERT=126dca49cc7c189ebe09f9d6667fc1c390b0a7f60f9685f5a8d46f7cf65f3819
ABIS="arm64-v8a armeabi-v7a x86_64"
die() { echo "::error::$*" >&2; exit 1; }
field() { sed -nE "s/^ *$2 = \"?([^\"]+)\"?$/\1/p" "$1/build.gradle.kts"; }

VERSION=$(field app versionName)
CODE=$(field app versionCode)
[[ $VERSION =~ ^[0-9]+(\.[0-9]+)+$ && $CODE =~ ^[0-9]+$ ]] || die "no version can be read from app/build.gradle.kts"
NEWS=fastlane/metadata/android/en-US/changelogs/$CODE.txt
[ -s "$NEWS" ] || die "$NEWS is missing: it says what is new"

case ${1:-} in
  version) echo "$VERSION" ;;
  sign)
    IN=$2 OUT=$3 KEY=$4
    TOOLS=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -n 1)
    mkdir -p "$OUT"
    for abi in $ABIS; do
      # The Artifacts app picks the APK for a phone by the processor in its name.
      name=yarn-$VERSION-$abi.apk
      # The password is the one of every debug key. What must stay secret is the file.
      "$TOOLS/apksigner" sign --ks "$KEY" --ks-pass pass:android --out "$OUT/$name" "$IN/app-$abi-release-unsigned.apk" ||
        die "signing failed: is the secret RELEASE_KEY the whole text of the key?"
      rm -f "$OUT/$name.idsig"
      found=$("$TOOLS/apksigner" verify --print-certs "$OUT/$name" | sed -nE 's/.*certificate SHA-256 digest: ([0-9a-f]{64})$/\1/p' | sort -u)
      [ "$found" = $CERT ] || die "$name is signed with another key than the other apps, so later updates could not be installed over it"
      badge=$("$TOOLS/aapt2" dump badging "$OUT/$name")
      [[ $badge == *"versionCode='$CODE' versionName='$VERSION'"* ]] || die "$name is not version $VERSION: $(sed -n 1p <<<"$badge")"
      [[ $badge == *"native-code: '$abi'"* ]] || die "$name is not for $abi"
    done
    cat "$NEWS" - >"$OUT/notes.md" <<END

**To install** (Android 8.0 or later): download \`yarn-$VERSION-arm64-v8a.apk\` below, open it, and allow the browser to install apps if Android asks. Very old phones need \`armeabi-v7a\`; \`x86_64\` is for emulators and Chromebooks.

A copy installed from a test build has another key. Save a backup in its settings, uninstall it, install this one and restore the backup.

No ads, accounts or tracking.
END
    echo "the APKs of $VERSION ($CODE) are signed"
    ;;
  *) die "release.sh version | sign <in> <out> <key>" ;;
esac
