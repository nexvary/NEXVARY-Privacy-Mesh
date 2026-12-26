#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
serial=${1:?Pass disposable emulator serial}
[[ $serial =~ ^emulator-[0-9]+$ ]]
device=(adb -s "$serial")
[[ $("${device[@]}" shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
pkg=com.nexvary.privacymesh.capture
files=(app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk)
packages=("$pkg" "$pkg.test")
# Validate both artifacts and both slots before making the first device change.
for i in 0 1; do
  badging=$(aapt2 dump badging "${files[i]}")
  id=$(sed -n "s/^package: name='\\([^']*\\)'.*/\\1/p" <<< "$badging")
  [[ $id == "${packages[i]}" ]] || { echo 'Unexpected lab package' >&2; exit 1; }
  grep -Fxq 'application-debuggable' <<< "$badging"
done
ready=$("${device[@]}" shell getprop sys.boot_completed | tr -d '\r')
[[ $ready == 1 ]] || { echo 'Android boot incomplete' >&2; exit 1; }
# An empty response to a filtered package listing can also mean the service is down.
installed=$("${device[@]}" shell pm list packages | tr -d '\r')
grep -Fxq 'package:android' <<< "$installed" || { echo 'Package manager unavailable' >&2; exit 1; }
for id in "${packages[@]}"; do
  if grep -Fxq "package:$id" <<< "$installed"; then echo 'Use a fresh AVD' >&2; exit 1; fi
done
for file in "${files[@]}"; do
  "${device[@]}" install "$file"
done
out=$(timeout 900 "${device[@]}" shell am instrument -w "$pkg.test/com.nexvary.privacymesh.LabRunner")
echo "$out"
grep -q 'MESH_LAB_OK 10' <<< "$out"
if [[ -n ${2:-} ]]; then
  mkdir -p "$2"
  for name in {en,ar}-{0..4}.png; do
    "${device[@]}" exec-out run-as "$pkg" cat "files/$name" > "$2/$name"
    test -s "$2/$name"
  done
fi
for scenario in restore reopen; do
  out=$(timeout 900 "${device[@]}" shell am instrument -w -e scenario "$scenario" "$pkg.test/com.nexvary.privacymesh.LabRunner")
  echo "$out"
  grep -q "MESH_MIGRATION_OK $scenario" <<< "$out"
done
