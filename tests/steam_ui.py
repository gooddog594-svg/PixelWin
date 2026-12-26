"""UI coverage on the disposable Android 17 emulator with LauncherFixture installed."""
import re
from launcher import adb, screen, tap

if not any(adb("shell", "getprop", key).strip() == b"1" for key in ("ro.kernel.qemu", "ro.boot.qemu")):
    raise RuntimeError("This test needs the disposable emulator")
package = "com.winlator.cmod"


def launch():
    adb("shell", "am", "start", "-W", "-n", package + "/.LiteActivity",
        "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER")
    return screen("Boot Windows", "Check startup files")


def phone_launch(installed):
    adb("shell", "am", "force-stop", package)
    adb("shell", "wm", "size", "1080x2400")
    adb("shell", "wm", "density", "420")
    launch()
    if installed:
        root = screen("Open Steam", "Installed Steam games", r"C:\My Games\Valve\Steam.exe",
                      "Steam troubleshooting")
        assert not any(node.get("text") == "Resume Steam setup" for node in root.iter("node"))
        tap(root, "Steam troubleshooting")
        tap(screen("Steam startup diagnostics", "Diagnostic launch", "Close"), "Close")
    else:
        root = screen("steam.exe missing", "Steam troubleshooting", "Search C: for Steam")
        tap(root, "Search C: for Steam")
        result = screen("Search complete", "Wine registry", r"C:\My Games\Valve\Steam.exe", "Close")
        tap(result, "Close")
        screen("Search complete", "Search C: for Steam")
    print("Phone layout passed for", "selected Steam" if installed else "Steam discovery", flush=True)
    adb("shell", "am", "force-stop", package)
    adb("shell", "wm", "size", "1080x2600")
    adb("shell", "wm", "density", "220")


adb("shell", "am", "force-stop", package)
result = adb("shell", "am", "instrument", "-w", "com.pixelwin.launchertest/.LauncherFixture")
print(result.decode(), flush=True)
assert b"fixture=ready" in result
phone_launch(False)
launch()
tap(screen("Local game saves"), "Local game saves")
tap(screen("Local game saves", "Back up", "Check or restore"), "Back up")
tap(screen("Saved Games/Test Game", "Cancel"), "Cancel")
home = screen("Resume Steam setup", "Steam troubleshooting")
tap(home, "Steam troubleshooting")
report = screen("Steam startup diagnostics", "Wine registry", "Review", r"C:\SteamSetup.exe is missing", "No cached installer")
tap(report, "Review")
location = screen("Steam location", r"C:\My Games\Valve\Steam.exe", "Save")
tap(location, "Save")
home = screen("Open Steam", "Resume Steam setup", "Installed Steam games")
tap(home, "Dismiss setup reminder")
screen("Reminder dismissed")
phone_launch(True)
launch()
home = screen("Open Steam", "Installed Steam games")
assert not any(node.get("text") == "Resume Steam setup" for node in home.iter("node"))
tap(screen("Steam DLL recovery"), "Steam DLL recovery")
tap(screen(r"bin\FileSystem_stdio.dll", "steamui.dll", "Retry direct", "Run setup", "Cancel"), "Cancel")
tap(screen("Installed Steam games"), "Installed Steam games")
games = screen("Fixture Game", "1 of 1 games", "Details")
tap(games, "Details")
details = screen("Steam library issues", "appmanifest_27.acf", "Rescan")
tap(details, "Rescan")
tap(screen("Fixture Game", "Favourites only", "Close"), "Close")
screen("Open Steam")
print("Android Steam recovery UI, saved selection and library rescan passed", flush=True)


def choose_row(root, starts):
    # List entries often delegate clicks to a containing row.
    for node in root.iter("node"):
        if node.get("text", "").startswith(starts):
            left, top, right, bottom = map(int, re.findall(r"\d+", node.attrib["bounds"]))
            if right > left and bottom > top:
                adb("shell", "input", "tap", str((left+right)//2), str((top+bottom)//2))
                return
    raise AssertionError("No row beginning with "+starts)


def select_archive():
    tap(screen("Local game saves"), "Local game saves")
    tap(screen("Check or restore", "Back up"), "Check or restore")
    choose_row(screen("PixelWin-save-"), "PixelWin-save-")


# This emulator has no accounts or host storage. Write only to its local Downloads.
tap(screen("Local game saves"), "Local game saves")
tap(screen("Check or restore", "Back up"), "Back up")
choose_row(screen("Saved Games/Test Game"), "Saved Games/Test Game")
picker = screen("Downloads", "PixelWin-save-", "Save")
tap(picker, "Save")
screen("Backup written and verified", "1 file", "3 bytes")
select_archive()
conflict = screen("Save backup", "already exists", "Close")
assert not any(node.get("text", "").casefold() == "restore" for node in conflict.iter("node"))
tap(conflict, "Close")
tap(screen("Find Steam in other environments"), "Find Steam in other environments")
choose_row(screen("Windows environments", "Restore test"), "Restore test")
tap(screen("Switch Windows environment?", "Switch"), "Switch")
screen("Using Restore test")
select_archive()
tap(screen("Save backup", "Test Game", "Restore"), "Restore")
screen("Restored in environment #8", "3 bytes")
tap(screen("Local game saves"), "Local game saves")
tap(screen("Check or restore", "Back up"), "Back up")
tap(screen("Saved Games/Test Game", "Cancel"), "Cancel")
print("Android system picker export, readback, no overwrite and cross-environment restore passed", flush=True)
