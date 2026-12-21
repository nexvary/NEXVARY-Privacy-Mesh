#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
serial=${1:?Pass disposable emulator serial}
[[ $serial =~ ^emulator-[0-9]+$ ]]
device=(adb -s "$serial")
[[ $("${device[@]}" shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
pkg=com.nexvary.privacymesh.capture
for file in app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk; do
  id=$(aapt2 dump badging "$file" | sed -n "s/^package: name='\([^']*\)'.*/\1/p")
  [[ $id == "$pkg" || $id == "$pkg.test" ]]
  [[ -z $("${device[@]}" shell pm list packages "$id") ]] || { echo 'Use a fresh AVD'; exit 1; }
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
