#!/usr/bin/env bash
# Installs the release APK and AOT-compiles it on the TV.
#
# Compose-heavy apps spend a lot of CPU on JIT on 1 GB TV boxes. Running
# `cmd package compile -m speed -f` after install removes that overhead and
# noticeably improves startup and focus scrolling on Cortex-A53 devices.
#
# Usage:
#   tools/install-tv.sh [path/to/app-release.apk]
#   ADB_SERIAL=192.168.0.75:5555 tools/install-tv.sh
set -euo pipefail

APK="${1:-app/build/outputs/apk/release/app-release.apk}"
ADB=(adb)
if [[ -n "${ADB_SERIAL:-}" ]]; then
  ADB+=(-s "$ADB_SERIAL")
fi

"${ADB[@]}" install -r "$APK"
"${ADB[@]}" shell cmd package compile -m speed -f tv.boosty.app || true
"${ADB[@]}" shell am force-stop tv.boosty.app || true
echo "Installed and AOT-compiled: tv.boosty.app"
