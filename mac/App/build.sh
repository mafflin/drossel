#!/bin/sh
# Builds and opens the Mac app.
set -eu
cd "$(dirname "$0")"

name="Drossel"
app="build/$name.app"
icon="AppIcon"
icon_sizes="16 32 128 256 512"

if pgrep -x "$name" > /dev/null; then
    echo "Quit $name first. Otherwise macOS would show the old version again."
    exit 1
fi

# The Command Line Tools can't build SwiftUI apps, even if they're the default.
xcode="/Applications/Xcode.app/Contents/Developer"
case "${DEVELOPER_DIR:-$(xcode-select --print-path)}" in
*/CommandLineTools*)
    if [ ! -d "$xcode" ]; then
        echo "Xcode isn't in Applications. Set DEVELOPER_DIR to its Contents/Developer folder."
        exit 1
    fi
    export DEVELOPER_DIR="$xcode"
    ;;
esac

swift build --configuration release --product "$name"
program="$(swift build --configuration release --show-bin-path)/$name"

rm -rf "$app"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources"
cp Info.plist "$app/Contents/"
cp -R Resources/cameras Resources/en.json "$app/Contents/Resources/"

# Swift marks the app as built for the oldest macOS it supports. Then macOS shows its old design.
oldest_macos="$(plutil -extract LSMinimumSystemVersion raw Info.plist)"
sdk="$(xcrun --sdk macosx --show-sdk-version)"
xcrun vtool -set-build-version macos "$oldest_macos" "$sdk" -replace \
    -output "$app/Contents/MacOS/$name" "$program"

# macOS wants the icon in several sizes, each also for Retina screens.
icons="build/$icon.iconset"
mkdir -p "$icons"
for size in $icon_sizes; do
    double=$((size * 2))
    file="$icons/icon_${size}x${size}"
    sips --resampleWidth "$size" "$icon.png" --out "$file.png" > /dev/null
    sips --resampleWidth "$double" "$icon.png" --out "$file@2x.png" > /dev/null
done
iconutil --convert icns --output "$app/Contents/Resources/$icon.icns" "$icons"

# With a certificate, macOS recognizes the next build as the same app and keeps its permissions.
identity="$(security find-identity -v -p codesigning | awk '/"Apple Development:/ { print $2; exit }')"
if [ -z "$identity" ]; then
    echo "No Apple Development certificate. macOS will ask for the Keychain again after each build."
    identity="-"
fi
# Without a timestamp, it also works offline.
codesign --force --sign "$identity" --timestamp=none --entitlements "$name.entitlements" "$app"
open "$app"
