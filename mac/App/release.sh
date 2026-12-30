#!/bin/sh
# Builds the Mac app for other people, as a zip. The README says how to open it the first time.
set -eu
cd "$(dirname "$0")"
. ./bundle.sh

folder="build/release"
app="$folder/$name.app"
version="$(plutil -extract CFBundleShortVersionString raw Info.plist)"
result="$folder/$name-$version.zip"

use_xcode
rm -rf "$folder"
make_app "$app" --arch arm64 --arch x86_64

chips="$(xcrun lipo -archs "$app/Contents/MacOS/$name")"
case "$chips" in
"arm64 x86_64" | "x86_64 arm64") ;;
*)
    echo "The app should be for Apple chips and Intel, but is only for: $chips"
    exit 1
    ;;
esac

# Without a certificate. A free one doesn't avoid the warning, and shows its owner's email address.
codesign --force --sign - --options runtime --entitlements "$name.entitlements" "$app"
codesign --verify --strict "$app"

ditto -c -k --keepParent "$app" "$result"
echo "Ready: mac/App/$result"
