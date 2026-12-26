#!/usr/bin/env bash
# Smoke test an installed PixelWin launcher on a disposable emulator.
set -euo pipefail
work=$(mktemp -d)
remote="/data/local/tmp/pixelwin-$$.xml"
cleanup() {
    timeout 10 adb shell rm -f "$remote" || true
    rm -rf "$work"
}
trap cleanup EXIT

# Shared storage can be unavailable during first boot. Use shell-owned
# storage and require a fresh, parseable hierarchy before tapping anything.
wait_for_screen() {
    local wanted=$1
    for attempt in 1 2 3 4; do
        if timeout 10 adb shell rm -f "$remote" &&
           timeout 55 adb shell uiautomator dump "$remote" &&
           timeout 15 adb exec-out cat "$remote" > "$work/screen.xml" &&
           python3 - "$work/screen.xml" "$wanted" <<'PY'
import re, subprocess, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1])
labels = {n.get("text", "").casefold(): n for n in root.iter("node")
          if n.get("package") == "com.winlator.cmod"}
if sys.argv[2] == "launcher":
    button = labels.get("set up pixelwin lite")
    if button is None or button.get("enabled") != "true":
        sys.exit(1)
    x, y, r, b = map(int, re.findall(r"[0-9]+", button.attrib["bounds"]))
    subprocess.run(["adb", "shell", "input", "tap", str((x+r)//2), str((y+b)//2)],
                   check=True, timeout=20)
elif not {"lite setup", "choose file", "cancel"} <= labels.keys():
    sys.exit(1)
PY
        then
            echo "Verified PixelWin $wanted"
            return
        fi
        sleep 3
    done
    echo "Could not confirm PixelWin $wanted" >&2
    return 1
}

timeout 50 adb shell am start -W -S -n com.winlator.cmod/.LiteActivity \
    -a android.intent.action.MAIN -c android.intent.category.LAUNCHER
wait_for_screen launcher
wait_for_screen setup
