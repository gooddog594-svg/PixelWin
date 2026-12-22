"""Android smoke test on a fresh emulator with no guest libraries or user files."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=20)


def screen(*expected):
    deadline = time.monotonic() + 45
    labels = []
    while time.monotonic() < deadline:
        try:
            adb("shell", "uiautomator", "dump", "/sdcard/window.xml")
            root = ET.fromstring(adb("exec-out", "cat", "/sdcard/window.xml"))
            labels = [node.get("text", "") for node in root.iter("node")]
            if all(any(value.casefold() in label.casefold() for label in labels) for value in expected):
                print("Visible:", *expected, flush=True)
                return root
        except (ET.ParseError, subprocess.CalledProcessError, subprocess.TimeoutExpired):
            pass
        time.sleep(1)
    raise AssertionError((expected, [s[:120] for s in labels if s][:15]))


def tap(root, text):
    for node in root.iter("node"):
        if node.get("text", "").casefold() != text.casefold():
            continue
        x, y, right, bottom = map(int, re.findall(r"\d+", node.attrib["bounds"]))
        if right > x and bottom > y and node.get("clickable") == "true":
            adb("shell", "input", "tap", str((x+right)//2), str((y+bottom)//2))
            return
    raise AssertionError("No clickable " + text)


home = screen("Set up PixelWin Lite", "Check startup files")
tap(home, "Check startup files")
report = screen("Runtime archive not installed", "Copy report", "Lite setup")
tap(report, "Lite setup")
setup = screen("Lite setup", "Choose file", "Continue")
tap(setup, "Cancel")
home = screen("Set up PixelWin Lite")
tap(home, "Set up PixelWin Lite")
screen("Lite setup", "Choose file", "Continue")
# Seed only the disposable emulator's empty app storage. No network requests.
tap(screen("Choose file", "Continue"), "Cancel")
partial = "no_backup/lite-a106e46f3da92263df269fcd1e2b4712b3a35f89e0aaa202e2b6821ab64a1fda.zip.partial"
adb("shell", "run-as", "com.winlator.cmod", "truncate", "-s", "350000000", partial)
home = screen("Check startup files")
tap(home, "Check startup files")
report = screen("Download interrupted", "50% saved", "Lite setup")
tap(report, "Lite setup")
setup = screen("Saved download", "350 MB", "Resume")
tap(setup, "Cancel")
adb("shell", "run-as", "com.winlator.cmod", "rm", partial)
