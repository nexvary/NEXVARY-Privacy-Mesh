#!/usr/bin/env bash
set -euo pipefail
apk=$(realpath "${1:?supply APK}")
mode=${2:?use reference, internal, internal-unsigned, unsigned or signed}
pkg=com.nexvary.privacymesh
version=1.1.0-RC1.4
code=39
if [[ "$mode" == internal-unsigned ]]; then
  pkg="$pkg.internal"
  mode=unsigned
fi
if [[ "$mode" == reference ]]; then
  version=1.0.2
  code=33
  [[ $(stat -c %s "$apk") == 38582340 ]]
  echo "68919afb78e7cc786b92f97a6d6b553c41ee8e62130d76afb05a58d3fa32f65e  $apk" | sha256sum -c
  expected=68dfa5c4b73ea01b5fae3dd13af6cd58184d2017ad58eec749944d2091779398
elif [[ "$mode" == signed || "$mode" == internal ]]; then
  if [[ "$mode" == internal ]]; then
    pkg="$pkg.internal"
    [[ "$EXPECTED_CERT_SHA256" == ca76514fe15e22648dd38c2c76861744c45be6b1cda812c1f9c16108cc28daff ]]
  fi
  expected=${EXPECTED_CERT_SHA256:?require trusted lowercase hex certificate digest}
  [[ "$expected" != 68dfa5c4b73ea01b5fae3dd13af6cd58184d2017ad58eec749944d2091779398 ]]
else
  [[ "$mode" == unsigned ]]
fi
sha256sum "$apk"
badging=$(aapt2 dump badging "$apk")
grep -F "package: name='$pkg' versionCode='$code' versionName='$version'" <<< "$badging"
grep -E '^(minSdkVersion|sdkVersion|targetSdkVersion|native-code|uses-permission|application-debuggable)' <<< "$badging"
if [[ "$mode" != reference ]]; then
  if grep -q 'application-debuggable' <<< "$badging"; then exit 1; fi
  python3 "$(dirname "$0")/ci.py" apk "$apk"
  grep -Ex "(minSdkVersion|sdkVersion):'26'" <<< "$badging"
  grep -Fx "targetSdkVersion:'37'" <<< "$badging"
fi
if [[ "$mode" == unsigned ]]; then
  apksigner version >/dev/null
  if apksigner verify "$apk" 2>/dev/null; then exit 1; fi
else
  report=$(apksigner verify --min-sdk-version 26 --verbose --print-certs "$apk")
  echo "$report"
  [[ "$expected" =~ ^[a-f0-9]{64}$ ]]
  actual=$(awk '/certificate SHA-256 digest:/ {print $NF}' <<< "$report" | sort -u)
  [[ "$actual" == "$expected" ]]
  if [[ "$mode" != reference ]] && grep -qi 'CN=Android Debug' <<< "$report"; then exit 1; fi
  grep -Fx 'Number of signers: 1' <<< "$report"
fi
