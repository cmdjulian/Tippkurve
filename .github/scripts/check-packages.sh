#!/usr/bin/env bash
# Installs every package in dist like a user would, and checks that the app keeps running. Leaves a screenshot of each.
set -euo pipefail

mkdir -p screenshots

screenshot() {
  case "$RUNNER_OS" in
    macOS) screencapture -x "screenshots/$1.png" ;;
    Linux) import -window root "screenshots/$1.png" ;;
    Windows)
      powershell -NoProfile -Command "
        Add-Type -AssemblyName System.Windows.Forms, System.Drawing
        \$area = [System.Windows.Forms.SystemInformation]::VirtualScreen
        \$image = New-Object System.Drawing.Bitmap \$area.Width, \$area.Height
        [System.Drawing.Graphics]::FromImage(\$image).CopyFromScreen(\$area.Location, [System.Drawing.Point]::Empty, \$area.Size)
        \$image.Save('screenshots/$1.png')"
      ;;
  esac
}

# start <name> <command...>
start() {
  local name="$1"
  shift
  "$@" > "screenshots/$name.log" 2>&1 &
  local pid=$!
  sleep 25
  screenshot "$name" || echo "::warning::No screenshot of $name"
  cat "screenshots/$name.log"
  if ! kill -0 "$pid" 2> /dev/null; then
    echo "::error::$name did not keep running"
    exit 1
  fi
  echo "$name runs"
  kill "$pid" || true
  if [[ "$RUNNER_OS" == Windows ]]; then taskkill //F //IM Tippkurve.exe || true; fi
  wait "$pid" || true
}

case "$RUNNER_OS" in
  macOS)
    hdiutil attach -nobrowse -mountpoint /tmp/tippkurve dist/*.dmg
    cp -R /tmp/tippkurve/Tippkurve.app /Applications/
    hdiutil detach /tmp/tippkurve
    codesign --verify --deep --strict /Applications/Tippkurve.app
    start dmg /Applications/Tippkurve.app/Contents/MacOS/Tippkurve
    ;;
  Windows)
    msi="$(cygpath -w "$(ls "$PWD"/dist/*.msi)")"
    powershell -NoProfile -Command "exit (Start-Process msiexec -ArgumentList '/i', '\"$msi\"', '/qn', '/l*v', 'screenshots\\install.log' -Wait -PassThru).ExitCode"
    app="$(find "$(cygpath "$LOCALAPPDATA")" "$(cygpath "$PROGRAMFILES")" -maxdepth 3 -name Tippkurve.exe 2> /dev/null | head -1)"
    echo "Installed to $app"
    start msi "$app"
    ;;
  Linux)
    Xvfb :99 -screen 0 1440x900x24 &
    export DISPLAY=:99
    sleep 2
    sudo apt-get install -y ./dist/*.deb
    start deb /opt/tippkurve/bin/Tippkurve
    chmod +x dist/*.AppImage
    start appimage ./dist/*.AppImage --appimage-extract-and-run
    ;;
esac
