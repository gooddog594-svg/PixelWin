"""UI coverage on the disposable Android 17 emulator with LauncherFixture installed."""
from launcher import adb, screen, tap

if not any(adb("shell", "getprop", key).strip() == b"1" for key in ("ro.kernel.qemu", "ro.boot.qemu")):
    raise RuntimeError("This test needs the disposable emulator")
package = "com.winlator.cmod"


def launch():
    adb("shell", "am", "start", "-W", "-n", package + "/.LiteActivity",
        "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER")
    return screen("Boot Windows", "Check startup files")


adb("shell", "am", "force-stop", package)
result = adb("shell", "am", "instrument", "-w", "com.pixelwin.launchertest/.LauncherFixture")
print(result.decode(), flush=True)
assert b"fixture=ready" in result
adb("shell", "wm", "size", "1080x2600")
adb("shell", "wm", "density", "220")
launch()
tap(screen("Local game saves"), "Local game saves")
tap(screen("Local game saves", "Back up", "Check or restore"), "Back up")
tap(screen("Saved Games/Test Game", "Cancel"), "Cancel")
home = screen("Resume Steam setup", "Steam troubleshooting")
tap(home, "Steam troubleshooting")
report = screen("Steam startup diagnostics", "Wine registry", "Review")
tap(report, "Review")
location = screen("Steam location", r"C:\My Games\Valve\Steam.exe", "Save")
tap(location, "Save")
home = screen("Open Steam", "Resume Steam setup", "Installed Steam games")
tap(home, "Dismiss setup reminder")
screen("Reminder dismissed")
adb("shell", "am", "force-stop", package)
launch()
home = screen("Open Steam", "Installed Steam games")
assert not any(node.get("text") == "Resume Steam setup" for node in home.iter("node"))
tap(home, "Installed Steam games")
games = screen("Fixture Game", "1 of 1 games", "Details")
tap(games, "Details")
details = screen("Steam library issues", "appmanifest_27.acf", "Rescan")
tap(details, "Rescan")
tap(screen("Fixture Game", "Favourites only", "Close"), "Close")
screen("Open Steam")
print("Android Steam recovery UI, saved selection and library rescan passed", flush=True)
