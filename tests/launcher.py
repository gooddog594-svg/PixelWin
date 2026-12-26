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


if __name__ == "__main__":
    home = screen("Set up PixelWin Lite", "Check startup files")
    tap(home, "Check startup files")
    report = screen("Runtime archive not installed", "Copy report", "Lite setup")
    tap(report, "Lite setup")
    setup = screen("Lite setup", "Choose file", "Continue")
    tap(setup, "Cancel")
    home = screen("Set up PixelWin Lite")
    tap(home, "Set up PixelWin Lite")
    screen("Lite setup", "Choose file", "Continue")
    tap(screen("Choose file", "Continue"), "Cancel")
    home = screen("Check startup files")
    tap(home, "Check startup files")
    tap(screen("Runtime archive not installed", "Copy report"), "Copy report")
    screen("Copied startup report", "Set up PixelWin Lite")

    # A stale shortcut should report the problem on both cold launch and a reused launcher.
    def open_stale_shortcut():
        adb("shell", "am", "start", "-W", "--activity-single-top",
            "-n", "com.winlator.cmod/.LiteActivity", "-a", "com.winlator.cmod.OPEN_PINNED_GAME",
            "--es", "shortcut", "00000000-0000-0000-0000-000000000000")
        return screen("Game shortcut unavailable", "Set up PixelWin Lite")


    home = open_stale_shortcut()
    tap(home, "Check startup files")
    tap(screen("Runtime archive not installed", "Copy report"), "Copy report")
    screen("Copied startup report")
    adb("shell", "am", "force-stop", "com.winlator.cmod")
    open_stale_shortcut()
