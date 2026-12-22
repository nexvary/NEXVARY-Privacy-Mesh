#!/usr/bin/env bash
# Existing, dedicated, offline QEMU guest with the signed internal app. No installation.
set -eu
root=$(cd "$(dirname "$0")/../.." && pwd)
export ANDROID_SERIAL=${1:?emulator-PORT}
api=${2:?API}
out=${3:?new evidence directory}
minutes=${4:-120}
[[ $ANDROID_SERIAL =~ ^emulator-[0-9]+$ && $api =~ ^3[56]$ && $minutes =~ ^(120|480)$ ]]
pkg=com.nexvary.privacymesh.internal
[[ $(adb shell getprop ro.kernel.qemu) == 1 && $(adb shell getprop ro.build.version.sdk) == "$api" ]]
[[ $(adb shell cmd connectivity airplane-mode) == enabled ]]
adb shell dumpsys package "$pkg" | grep -q 'versionCode=38 '
mkdir "$out"
date -u +%FT%TZ >"$out/start.txt"
adb shell 'getconf PAGE_SIZE; grep MemTotal /proc/meminfo; wm size; wm density; getprop ro.product.cpu.abi; settings get global animator_duration_scale' >"$out/guest.txt"
python3 "$root/tools/lab35.py" --dedicated-offline-lab --settle-home --emulator "$ANDROID_SERIAL" --package "$pkg" --api "$api" --output "$out/trials.csv" --minutes "$minutes" --counts 1 1 4 2 --stop-after 6 >"$out/status.txt" 2>&1 &
job=$!
while kill -0 "$job" 2>/dev/null;do
 {
 date -u +%FT%TZ
 cat /proc/loadavg
 grep MemAvailable /proc/meminfo
 timeout 100 adb shell "pidof $pkg; dumpsys meminfo -s $pkg|grep -E 'TOTAL PSS|Java Heap|Native Heap'; dumpsys gfxinfo $pkg|grep -E '^Total frames rendered:|^Janky frames:'; dumpsys activity exit-info $pkg |grep -E 'process=$pkg reason=' |head -5; logcat -b events -d -s am_anr am_crash -v tag |grep -F '$pkg'|cut -d: -f1|sort|uniq -c" || echo 'incomplete sample'
 } >>"$out/samples.txt"
 sleep 60
done
rc=0
wait "$job" || rc=$?
date -u +%FT%TZ >"$out/end.txt"
echo "$rc" >>"$out/status.txt"
timeout 120 adb shell "logcat -d -b system -b main -s ActivityTaskManager -v threadtime | grep -E '(Displayed|Fully drawn) $pkg/'" |sed -E 's/^.*(Displayed|Fully drawn) .*: \+([0-9sm.]+).*$/\1 \2/' |grep -E '^(Displayed|Fully drawn) [0-9sm.]+$' >"$out/display.txt" || true
exit "$rc"
