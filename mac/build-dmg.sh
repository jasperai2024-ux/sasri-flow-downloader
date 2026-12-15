#!/bin/bash
# Builds "SaSri Flow Downloader" for Apple silicon Macs and puts the DMG on your Desktop.
# Run in Terminal:  bash path/to/mac/build-dmg.sh
set -euo pipefail
cd "$(dirname "$0")"

if ! xcode-select -p >/dev/null 2>&1; then
  echo "Apple's free developer tools are needed. A window will open: click Install."
  xcode-select --install || true
  echo "When the install has finished, run this script again."
  exit 1
fi

echo "1/4  Building the app…"
swift build -c release --arch arm64

APP="SaSri Flow Downloader.app"
rm -rf "$APP" AppIcon.iconset dmg
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources/bin"
cp .build/arm64-apple-macosx/release/SaSriFlow "$APP/Contents/MacOS/"
cp Info.plist "$APP/Contents/"
cp logo.png "$APP/Contents/Resources/"
mkdir AppIcon.iconset
for s in 16 32 128 256 512; do
  sips -z $s $s icon.png --out AppIcon.iconset/icon_${s}x${s}.png >/dev/null
  sips -z $((s*2)) $((s*2)) icon.png --out AppIcon.iconset/icon_${s}x${s}@2x.png >/dev/null
done
iconutil -c icns AppIcon.iconset -o "$APP/Contents/Resources/AppIcon.icns"

echo "2/4  Adding the video engine (yt-dlp and ffmpeg)…"
BIN="$APP/Contents/Resources/bin"
curl -fL --progress-bar -o "$BIN/yt-dlp" https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp_macos
curl -fL --progress-bar -o ffmpeg.zip https://ffmpeg.martin-riedl.de/redirect/latest/macos/arm64/release/ffmpeg.zip
curl -fL --progress-bar -o ffprobe.zip https://ffmpeg.martin-riedl.de/redirect/latest/macos/arm64/release/ffprobe.zip
unzip -o -q ffmpeg.zip -d "$BIN" && unzip -o -q ffprobe.zip -d "$BIN"
rm -f ffmpeg.zip ffprobe.zip
chmod +x "$BIN"/*

echo "3/4  Signing…"
codesign --force --deep -s - "$APP"

echo "4/4  Making the DMG…"
mkdir dmg && cp -R "$APP" dmg/ && ln -s /Applications dmg/Applications
OUT="$HOME/Desktop/SaSri-Flow-Downloader-2.0.0-AppleSilicon.dmg"
hdiutil create -volname "SaSri Flow Downloader" -srcfolder dmg -ov -format UDZO "$OUT" >/dev/null
rm -rf dmg AppIcon.iconset

echo ""
echo "Done: $OUT"
open -R "$OUT"
