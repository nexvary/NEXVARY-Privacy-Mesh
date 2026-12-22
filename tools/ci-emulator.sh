#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
[[ ${GITHUB_ACTIONS:-} == true && ${RUNNER_ENVIRONMENT:-} == github-hosted ]]
if [[ ! -r /dev/kvm || ! -w /dev/kvm ]]; then
  echo 'Emulator requested but KVM unavailable' >&2
  exit 1
fi
export PATH="$ANDROID_HOME/build-tools/37.0.0:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
export ANDROID_AVD_HOME
ANDROID_AVD_HOME=$(mktemp -d "$RUNNER_TEMP/mesh-avd.XXXXXXXX")
api=${MESH_API:-35}
[[ "$api" == 35 || "$api" == 36 ]]
image="system-images;android-$api;default;x86_64"
sdkmanager emulator "$image"
avdmanager create avd --name mesh35 --package "$image" <<< no
./gradlew --no-daemon -PlabCapture :app:assembleDebug :app:assembleDebugAndroidTest
serial=emulator-5580
adb start-server
devices=$(adb devices)
[[ $(wc -l <<< "$devices") == 1 ]]
emulator -avd mesh35 -port 5580 -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader_indirect -accel on >"$RUNNER_TEMP/mesh-emulator.log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
for _ in {1..120}; do
  kill -0 "$pid"
  if [[ $(timeout 5 adb -s "$serial" shell getprop sys.boot_completed 2>/dev/null) == 1 ]]; then
    [[ $(adb -s "$serial" shell getprop ro.build.version.sdk) == "$api" ]]
    [[ $(adb -s "$serial" emu avd name | head -n1 | tr -d '\r') == mesh35 ]]
    bash tools/run-lab.sh "$serial"
    exit 0
  fi
  sleep 2
done
echo 'AVD boot timed out' >&2
exit 1
