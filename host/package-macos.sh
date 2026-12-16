#!/bin/sh
set -eu
cd "$(dirname "$0")"
arch=$(uname -m)
case "$arch" in
    arm64) rid=osx-arm64 ;;
    x86_64) rid=osx-x64 ;;
    *) echo "不支持的 macOS 架构" >&2; exit 1 ;;
esac

output="$PWD/Nook.Desktop/bin/Release"
dotnet publish Nook.Desktop -c Release -r "$rid"
published="$output/net11.0/$rid/publish"
stage=$(mktemp -d "$output/package.XXXXXXXX")
trap 'rm -rf "$stage"' EXIT
app="$stage/Nook.app"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources"
cp Nook.Desktop/Info.plist "$app/Contents/"
plutil -lint "$app/Contents/Info.plist"

icons="$stage/Nook.iconset"
mkdir "$icons"
for px in 16 32 128 256 512; do
    sips -s format png -Z "$px" Nook.Desktop/Assets/Application.png --out "$icons/icon_${px}x${px}.png" >/dev/null
    sips -s format png -Z "$((px * 2))" Nook.Desktop/Assets/Application.png --out "$icons/icon_${px}x${px}@2x.png" >/dev/null
done
iconutil -c icns "$icons" -o "$app/Contents/Resources/Nook.icns"

install -m 755 "$published/Nook" "$app/Contents/MacOS/Nook"
for lib in "$published"/*.dylib; do
    dest="$app/Contents/MacOS/$(basename "$lib")"
    lipo "$lib" -thin "$arch" -output "$dest"
    codesign --force --sign - "$dest"
done
codesign --force --sign - "$app"
codesign --verify --deep --strict "$app"
if [ -d "$output/Nook.app" ]; then
    mv "$output/Nook.app" "$stage/previous.app"
fi
mv "$app" "$output/Nook.app"
printf '%s\n' "$output/Nook.app"
