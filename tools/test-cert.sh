#!/usr/bin/env bash
set -eu
# Test both formats printed by Android Build Tools using the lab APK only.
apk=${1:?debug APK}
report=$(apksigner verify --verbose --print-certs "$apk")
actual=$(awk '/certificate SHA-256 digest:/ {print $NF}' <<< "$report" | sort -u)
[[ "$actual" =~ ^[a-f0-9]{64}$ ]]
grep -Fx 'Number of signers: 1' <<< "$report"
grep -qi 'CN=Android Debug' <<< "$report"
echo "$actual"
