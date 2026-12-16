# SaSri Flow Downloader for Mac (Electron)

Built on Linux, no Mac needed:

    cd mac-app && npm install --omit=optional && npm i -D electron@33.2.1 @electron/packager@18
    npx @electron/packager . "SaSri Flow Downloader" --platform=darwin --arch=arm64 --electron-version=33.2.1 \
      --icon=icon.icns --app-bundle-id=com.sasri.flowdownloader --app-version=2.0.1 --build-version=201 \
      --protocol=magnet --protocol-name="Magnet link" --extend-info=extend-info.plist --out=/tmp/pkg --overwrite \
      --ignore="^/node_modules/(electron|@electron)"
    rcodesign sign "/tmp/pkg/SaSri Flow Downloader-darwin-arm64/SaSri Flow Downloader.app"
    # then make the DMG (xorriso, Rock Ridge) with the app and an Applications link

The video engine (yt-dlp, ffmpeg) and the VPN engine (Tor) download on first use.
