#!/usr/bin/env bash
# Existing offline lab. Install only the exact three synthetic measurement packages.
set -eu
export ANDROID_SERIAL=${1:?guest}
api=${2:?api}
dest=${3:?folder}
[[ $ANDROID_SERIAL == emulator-5588 || $ANDROID_SERIAL == emulator-5578 ]]
[[ $api == 35 || $api == 36 ]]
[[ $(adb shell getprop ro.kernel.qemu) == 1 && $(adb shell getprop ro.build.version.sdk) == "$api" ]]
[[ $(adb shell cmd connectivity airplane-mode) == enabled ]]
pkg=com.nexvary.privacymesh.capture
[[ -z $(adb shell pm list packages "$pkg") ]]
for code in 36 37 38;do
 case $code in
  36) file=../../perf/capture.apk; sha=192acbc9bcc14153e53f4d47ac309965d3e659738953cb022115c4d8af9228a9 ;;
  37) file=../../r12/capture.apk; sha=434ce1cc73475c1e4569a5f5fcc5695cde8d61b7cb7ed502e01b3c37bff47233 ;;
  38) file=../capture.apk; sha=28801bcb4517892e35ffe13895ae030f9aaed3a9c14b59534b10f388c7fb07bd ;;
 esac
 echo "$sha  $file" | sha256sum -c
 apksigner verify --print-certs "$file" | grep -F 'certificate SHA-256 digest: 5e0081bd739ff6126ba14b62b835149b8d5e91978660ddbc39bb126041153e1d'
 out="$dest/capture$api-$code"
 mkdir "$out"
 echo "$sha" >"$out/hash.txt"
 timeout 440 adb install --no-streaming -r "$file"
 adb shell dumpsys package "$pkg" | grep -F "versionCode=$code "
 sleep 60
 adb shell 'getconf PAGE_SIZE; grep MemTotal /proc/meminfo; wm size; wm density; getprop ro.product.cpu.abi; settings get global animator_duration_scale' >"$out/guest.txt"
 date -u +%FT%TZ >"$out/start.txt"
 python3 tools/rc13/observe.py "$ANDROID_SERIAL" "$api" "$out" --capture >"$out/observer.txt" 2>&1 &
 monitor=$!
 python3 tools/lab35.py --dedicated-offline-lab --settle-home --emulator "$ANDROID_SERIAL" --package "$pkg" --api "$api" --output "$out/trials.csv" --counts 12 12 12 0 --stop-after 6 >"$out/status.txt" 2>&1 &
 job=$!
 while kill -0 "$job" 2>/dev/null;do
  {
   date -u +%FT%TZ
   cat /proc/loadavg
   grep MemAvailable /proc/meminfo
   timeout 90 adb shell "pidof $pkg; dumpsys meminfo -s $pkg|grep -E 'TOTAL PSS|Java Heap|Native Heap'; dumpsys gfxinfo $pkg|grep -E '^Total frames rendered:|^Janky frames:'; logcat -b events -d -s am_anr am_crash -v tag |grep -F '$pkg'|cut -d: -f1|sort|uniq -c" || echo incomplete
  } >>"$out/samples.txt"
  sleep 55
 done
 wait "$job" || echo 'Review unconfirmed trials'
 date -u +%FT%TZ >"$out/end.txt"
 wait "$monitor"
 [[ $(wc -l < "$out/trials.csv") == 37 ]]
done
