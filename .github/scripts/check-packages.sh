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

# Waits until the app has drawn its window, because a black screen would count as running otherwise.
wait_for_window() {
  for _ in {1..60}; do
    screenshot "$1"
    if xwininfo -root -tree | grep -q '"Tippkurve"' && (( $(identify -format %k "screenshots/$1.png") > 50 )); then
      # The first frame does not have to be the last one.
      sleep 5
      screenshot "$1"
      return
    fi
    sleep 1
  done
  cat "screenshots/$1.log"
  echo "::error::$1 has not drawn a window within a minute"
  exit 1
}

# start <name> <command...>
start() {
  local name="$1"
  shift
  "$@" > "screenshots/$name.log" 2>&1 &
  local pid=$!
  if [[ "$RUNNER_OS" == Linux ]]; then
    wait_for_window "$name"
  else
    sleep 25
    screenshot "$name" || echo "::warning::No screenshot of $name"
  fi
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
    if [[ -z "${TIPPKURVE_SESSION:-}" ]]; then
      Xvfb :99 -screen 0 1440x900x24 &
      sleep 2
      # Services of the session need to know the display. Those of the runner do not, and let the app wait for them.
      DISPLAY=:99 TIPPKURVE_SESSION=1 dbus-run-session -- "$0"
      exit
    fi
    sudo apt-get install -y ./dist/*.deb
    start deb /opt/tippkurve/bin/Tippkurve
    chmod +x dist/*.AppImage
    start appimage ./dist/*.AppImage --appimage-extract-and-run
    ;;
esac
