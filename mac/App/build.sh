#!/bin/sh
# Builds and opens the Mac app.
set -eu
cd "$(dirname "$0")"
. ./bundle.sh

app="build/$name.app"

if pgrep -x "$name" > /dev/null; then
    echo "Quit $name first. Otherwise macOS would show the old version again."
    exit 1
fi

use_xcode
make_app "$app"

# With a certificate, macOS recognizes the next build as the same app and keeps its permissions.
identity="$(security find-identity -v -p codesigning | awk '/"Apple Development:/ { print $2; exit }')"
if [ -z "$identity" ]; then
    echo "No Apple Development certificate. macOS will ask for the Keychain again after each build."
    identity="-"
fi
# Without a timestamp, it also works offline.
codesign --force --sign "$identity" --timestamp=none --options runtime \
    --entitlements "$name.entitlements" "$app"
open "$app"
