#!/system/bin/sh
# Run as root on an isolated lab AVD only, never against a personal device.
set -eu
[ "$(getprop ro.kernel.qemu)" = 1 ]
[ "$(getprop ro.build.type)" = userdebug ]
[ "$(id -u)" = 0 ]
app=com.nexvary.privacymesh.debug
runner=$app.test/com.nexvary.privacymesh.LabRunner
uid=$(pm list packages -U "$app" | awk -v app="package:$app" '$1==app {print substr($2,5)}')
[ -n "$uid" ]
cd /data/local/tmp
umask 077
cap=''
n=0
cleanup() {
    if [ -n "$cap" ]; then kill -INT "$cap" || true; wait "$cap" || true; cap=''; fi
}
remove_counts() {
    cleanup
    for ipt in iptables ip6tables; do
        "$ipt" -w 3 -D OUTPUT -o wlan0 -m owner --uid-owner "$uid" -j MESH39QA || true
        "$ipt" -w 3 -F MESH39QA || true
        "$ipt" -w 3 -X MESH39QA || true
    done
}
for ipt in iptables ip6tables; do
    if "$ipt" -S MESH39QA >/dev/null 2>&1; then exit 2; fi
done
trap remove_counts EXIT
for ipt in iptables ip6tables; do
    "$ipt" -w 3 -N MESH39QA
    "$ipt" -w 3 -A MESH39QA -p tcp --syn
    "$ipt" -w 3 -A MESH39QA -p tcp -m multiport --dports 53,853,80
    "$ipt" -w 3 -A MESH39QA -p udp -m multiport --dports 53,853
    "$ipt" -w 3 -A MESH39QA -j RETURN
    "$ipt" -w 3 -I OUTPUT 1 -o wlan0 -m owner --uid-owner "$uid" -j MESH39QA
done
trap 'exit 1' HUP INT TERM
for mode in idle live-tor-check live-tor live-tor-check live-tor; do
    n=$((n+1))
    echo "trial $n $mode"
    ip route get 1.1.1.1 | grep -q 'dev wlan0'
    am force-stop "$app"
    sleep 3
    for ipt in iptables ip6tables; do "$ipt" -w 3 -Z MESH39QA; done
    tcpdump --immediate-mode -i wlan0 -p -s 0 -U -w "mesh39b-$n.pcap" 2>"mesh39b-$n.stats" &
    cap=$!
    sleep 3
    kill -0 "$cap"
    if [ "$mode" = idle ]; then sleep 45; else
        am instrument -w -e scenario "$mode" "$runner"
    fi
    sleep 3
    cleanup
    cat "mesh39b-$n.stats"
    for ipt in iptables ip6tables; do "$ipt" -w 3 -nvxL MESH39QA | tail -4 | awk '{print $1,$2}'; done
    ip route get 1.1.1.1 | grep -q 'dev wlan0'
done
