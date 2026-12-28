# Puts the Mac app together. Used by build.sh and release.sh, from this folder.

name="Drossel"
icon="AppIcon"
icon_sizes="16 32 128 256 512"

# The Command Line Tools can't build SwiftUI apps, even if they're the default.
use_xcode() {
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
}

# Creates the unsigned app $1. The other arguments go to `swift build`.
make_app() {
    app="$1"
    shift
    swift build --configuration release --product "$name" "$@"
    program="$(swift build --configuration release --show-bin-path "$@")/$name"

    rm -rf "$app"
    mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources"
    cp Info.plist "$app/Contents/"
    cp -R Resources/cameras Resources/en.json "$app/Contents/Resources/"
    add_program "$app" "$program"
    add_icon "$app"
}

# Swift marks the app as built for the oldest macOS it supports. Then macOS shows its old design.
add_program() {
    oldest_macos="$(plutil -extract LSMinimumSystemVersion raw Info.plist)"
    sdk="$(xcrun --sdk macosx --show-sdk-version)"
    xcrun vtool -set-build-version macos "$oldest_macos" "$sdk" -replace \
        -output "$1/Contents/MacOS/$name" "$2"
}

# macOS wants the icon in several sizes, each also for Retina screens.
add_icon() {
    icons="build/$icon.iconset"
    mkdir -p "$icons"
    for size in $icon_sizes; do
        double=$((size * 2))
        file="$icons/icon_${size}x${size}"
        sips --resampleWidth "$size" "$icon.png" --out "$file.png" > /dev/null
        sips --resampleWidth "$double" "$icon.png" --out "$file@2x.png" > /dev/null
    done
    iconutil --convert icns --output "$1/Contents/Resources/$icon.icns" "$icons"
}
