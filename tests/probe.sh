#!/bin/bash
# Instrument only SpacePro63. No install or capture targets a physical device.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -f ../../env.sh ]]; then source ../../env.sh; fi
id=${TIDE_EMULATOR:-emulator-5554}
[[ "$id" = emulator-* && "$(adb -s "$id" shell getprop ro.product.device | tr -d '\r')" = *emulator* ]] || exit 2
function sim(){ adb -s "$id" "$@"; }
./gradlew --offline -PsampleTime="${1:-8.6}" -PsealedDoor="${2:-false}" -PpassthroughLab="${3:-false}" -PclipPlane="${4:-false}" -PomitTag="${5:-false}" assembleDebug
sim shell am force-stop dev.tidegate.mr.probe
sim install -r build/outputs/apk/debug/Tidegate-debug.apk
sim shell run-as dev.tidegate.mr.probe rm -f files/sample
sim shell am start -W -n dev.tidegate.mr.probe/dev.tidegate.mr.TideActivity
