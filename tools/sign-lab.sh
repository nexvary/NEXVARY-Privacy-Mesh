#!/usr/bin/env bash
# Only for the independent internal ID. Never create or use a production signing key here.
set -euo pipefail
umask 077
: "${MESH_LAB_STORE:?Path to private PKCS12 outside Git}"
: "${MESH_LAB_PASS_FILE:?Path to lab password file outside Git}"
: "${EXPECTED_CERT_SHA256:?Trusted lab cert SHA-256 hex}"
input="${1:?Unsigned internal APK}"
output="${2:?New signed lab output path}"
[[ ! -e "$output" && ! -L "$output" ]] || exit 2
badging=$(aapt2 dump badging "$input")
grep -Fq "package: name='com.nexvary.privacymesh.internal' versionCode='38' versionName='1.1.0-RC1.3'" <<< "$badging"
zipalign -c -P 16 4 "$input"
tmp=$(mktemp -d)
trap 'rm -f "$tmp/signed.apk"; rmdir "$tmp"' EXIT
apksigner sign --min-sdk-version 26 --v4-signing-enabled false --ks "$MESH_LAB_STORE" --ks-key-alias mesh-lab --ks-pass "file:$MESH_LAB_PASS_FILE" --out "$tmp/signed.apk" "$input"
"$(dirname "$0")/check-apk.sh" "$tmp/signed.apk" internal
cp -n "$tmp/signed.apk" "$output"
cmp "$tmp/signed.apk" "$output"
