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
run_scenario() {
  local name=$1 expected=$2 out status
  shift 2
  # Raw mode preserves the Android result code even when the runner returns a stream.
  out=$(timeout 900 "${device[@]}" shell am instrument -r -w "$@" "$pkg.test/com.nexvary.privacymesh.LabRunner") || {
    status=$?
    if [[ $status == 124 ]]; then
      echo "$name timed out after 900 seconds" >&2
    else
      echo "$name instrumentation command failed ($status)" >&2
    fi
    return "$status"
  }
  out=${out//$'\r'/}
  if ! grep -Eq "(^|[= ])$expected([[:space:]]|$)" <<< "$out" ||
     ! grep -Fxq 'INSTRUMENTATION_CODE: -1' <<< "$out" ||
     grep -Eq 'MESH_LAB_FAIL|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED' <<< "$out"; then
    echo "$name did not confirm success" >&2
    return 1
  fi
  echo "$expected"
}
run_scenario views 'MESH_LAB_OK 10'
if [[ -n ${2:-} ]]; then
  mkdir -p "$2"
  for name in {en,ar}-{0..4}.png; do
    "${device[@]}" exec-out run-as "$pkg" cat "files/$name" > "$2/$name"
    test -s "$2/$name"
  done
fi
for scenario in restore reopen; do
  run_scenario "$scenario" "MESH_MIGRATION_OK $scenario" -e scenario "$scenario"
done
if [[ ${MESH_EXTENDED_LAB:-0} == 1 ]]; then
  # These scenarios require the restored synthetic dataset and mutate only the lab vault.
  run_scenario seed 'MESH_RECORDS_OK seed 250' -e scenario seed
  run_scenario check-records 'MESH_RECORDS_OK check-records 250' -e scenario check-records
  run_scenario recreate 'MESH_LAB_OK recreated 3' -e scenario recreate
  run_scenario slim 'MESH_LAB_OK slim' -e scenario slim
  run_scenario check-records 'MESH_RECORDS_OK check-records 250' -e scenario check-records
fi
