#!/usr/bin/env bash
# Puts the finished packages into dist, and makes an AppImage on Linux.
set -euo pipefail

version="$1"
name="$2"
built=desktopApp/build/compose/binaries/main
mkdir -p dist

case "$name" in
  macos-*) cp $built/dmg/*.dmg "dist/Tippkurve-$version-$name.dmg" ;;
  windows-*) cp $built/msi/*.msi "dist/Tippkurve-$version-$name.msi" ;;
  linux-*)
    work="$(mktemp -d)"

    # jpackage only finds what the app is linked to, but the login loads the web view while it runs.
    dpkg-deb -R $built/deb/*.deb "$work/deb"
    sed -i 's/^Depends: .*/&, libwebkit2gtk-4.1-0, libgtk-3-0/' "$work/deb/DEBIAN/control"
    grep '^Depends: .*webkit' "$work/deb/DEBIAN/control"
    # Without this folder, adding the app to the menu fails, and with it the whole installation. Small systems lack it.
    mkdir -p "$work/deb/usr/share/desktop-directories"
    dpkg-deb --root-owner-group -b "$work/deb" "dist/Tippkurve-$version-$name.deb"

    app="$work/AppDir"
    mkdir -p "$app/usr"
    cp -R "$work/deb/opt/tippkurve/." "$app/usr/"
    ln -s usr/bin/Tippkurve "$app/AppRun"
    cp desktopApp/icons/icon.png "$app/tippkurve.png"
    cat > "$app/tippkurve.desktop" <<'DESKTOP'
[Desktop Entry]
Type=Application
Name=Tippkurve
Exec=Tippkurve
Icon=tippkurve
Categories=Sports;Game;
DESKTOP

    arch="$(uname -m)"
    case "$arch" in
      x86_64) sum=ed4ce84f0d9caff66f50bcca6ff6f35aae54ce8135408b3fa33abfc3cb384eb0 ;;
      aarch64) sum=f0837e7448a0c1e4e650a93bb3e85802546e60654ef287576f46c71c126a9158 ;;
    esac
    curl --proto '=https' -fsSL -o "$work/appimagetool" "https://github.com/AppImage/appimagetool/releases/download/1.9.1/appimagetool-$arch.AppImage"
    echo "$sum  $work/appimagetool" | sha256sum -c
    chmod +x "$work/appimagetool"
    ARCH="$arch" "$work/appimagetool" --appimage-extract-and-run "$app" "dist/Tippkurve-$version-$name.AppImage"
    ;;
esac
ls -lh dist
