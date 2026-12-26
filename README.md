# PixelWin 0.1.29-dev · experimental ARM64 build

Android 14+ development fork of Winlator Cmod aimed at Pixel 8a. Runs locally. No root, remote desktop, subscription, Windows ISO or separate PC is required for Lite setup. No Android device was available for testing. Do not rely on the preview for important files or Steam credentials.

## Steam startup changes in 0.1.29

- PixelWin checks five Steam locations on C drive. It prefers a client with readable, nonempty `steamui.dll` and `bin\FileSystem_stdio.dll`. If none has both, it still lets Steam run its updater.
- The launch command and Wine DLL search path use the same Steam folder. Existing Wine search paths are preserved. Each process gets its own environment snapshot.
- Open **Steam troubleshooting** to check the two DLLs. **Diagnostic launch** uses normal Steam settings even if safe mode is saved. After exiting, **View last Wine debug log** can identify missing dependencies. The report checks Windows headers and CPU types in the background. A valid header cannot confirm that every dependency is installed.
- If Steam reports missing files, allow updates to complete. If setup was interrupted, back up local saves and use **Run Steam setup again** in the folder shown in the report. Keep the existing environment.

## Changes in 0.1.6

- Enable **Configure → Lightweight launch** to skip the virtual desktop wrapper and Wine menu setup for direct launches. Disable it if input fails or the session closes early.
- Set the DXVK frame cap separately from render resolution, output limit and thermal scaling. The 50 FPS option leaves Android refresh settings alone.
- Save individual Steam game settings without launching. Select a startup target and cancel automatic startup within three seconds.
- Controller workers now exit on session teardown. Rumble checks slow down before controller initialisation or when vibration and turbo are disabled.

## Install

1. Use the signed APK on a test device. The package ID is com.winlator.cmod because the native filesystem contains absolute paths. It conflicts with other builds of Cmod. Do not uninstall another build to try this without first backing up its data. This build uses a development signature. A different signing key cannot update it in place.
2. Select **Set up PixelWin Lite**. Allow at least 5 GB free and keep the app open. It fetches a 699,660,031-byte pinned upstream release from GitHub, checks SHA-256 and opens it as an archive. It does not install the upstream APK. Runtime extraction can take several minutes. The downloaded archive remains in app-private storage. Retry setup to resume interrupted downloads. Servers ignoring range requests trigger a full restart. The complete archive must pass SHA-256 verification before replacement.
3. Run **Test x64 and Direct3D 11**. This launches the included Windows binary through Wine. A pass requires D3D feature level 11, texture creation, clear, copy and all 256 pixels matching after readback. A missing dialog is inconclusive. A pass does not identify a particular GPU or prove Steam compatibility.
4. Try **Windows desktop** or import a trusted, self-contained EXE with Android's document picker. Import replaces C:\PixelWin.exe. It does not copy adjacent data files. Windows code can access PixelWin data, including login sessions. Containers are not security boundaries.
5. **Install Steam from Valve** fetches the official Windows installer and rejects changes to its pinned hash. Use its default path. The next home refresh offers **Open Steam** if steam.exe exists. The app does not handle passwords, bypass Steam ownership or modify Steam. Installation, sign-in and games remain untested.

## Implementation

Lite selects the Bionic Linux userspace, Proton 9 ARM64EC, FEXCore 2507, DXVK 1.10.1 and system Vulkan wrapper. The Cmod engine also has Box64 and x86-64 Proton paths. All four presets use 1280×720. DXVK frame limits are 30, 40, 60 and uncapped. These are requested limits. No measured frame rates are claimed. Android manages CPU scheduling and thermal protection.

The compatibility runtime is downloaded at first setup. Custom ISO boot, QEMU, snapshots, automatic component upgrades, in-game adaptive resolution, device-verified FSR, automatic Steam game configuration and native Minecraft Java integration are absent. Upstream management screens are experimental. External file operations may fail because broad storage access has been removed. Android launcher shortcuts and optional legacy features are unverified.

## Measurements

Enable **Record session metrics** and launch a session. On return select **Export measurements**. CSV is local, sampled every five seconds while foregrounded and rotated at 2 MiB. Resume time groups samples. Divide the change in cumulative host CPU milliseconds by elapsed milliseconds and multiply by 100 for percent of one core. PSS and CPU cover the Android host only. They exclude guest processes. Charge is device-wide. Battery temperature is in tenths of °C. Thermal status is Android's severity code. Window update events are not FPS. Unsupported charge readings are blank.

No physical tests or benchmark results exist for Terraria, Stardew Valley, Half-Life 2, Portal 2, Left 4 Dead 2, Garry's Mod, Undertale, Hollow Knight or Minecraft Java. Steam Guard, persistent login, Cloud, offline mode, controllers, audio, graphics acceleration, thermals and sustained performance all require device testing.

## Build and check

Use Linux x86-64, JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. Set ANDROID_HOME. The probe is checked in and can be rebuilt with NDK 27.0.12077973. Native runtime libraries are prebuilt. Fresh signing keys and metadata mean APK bytes may differ.

```sh
bash probe/build.sh
mkdir -p /tmp/pw-tests
javac -d /tmp/pw-tests tests/TransferTest.java app/src/main/java/com/winlator/cmod/core/Transfer.java
java -cp /tmp/pw-tests TransferTest
./gradlew --no-configuration-cache --build-cache assembleDebug
APK=app/build/outputs/apk/debug/app-debug.apk
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose "$APK"
python3 tests/package_check.py "$APK"
```

For optional upstream validation, pass a local SteamSetup.exe path to TransferTest and run `python3 tests/runtime.py /path/to/Winlator-Cmod-v13.1.1.apk` with zstd installed. These checks inspect files only. The Actions workflow builds on push, pull request or manual dispatch and caches Gradle dependencies. CI has not run remotely.

The minimum API is 34. The inherited target API 28 permits guest execution from private storage and may cause Android compatibility warnings. The Google Play expiry lint rule is excluded for this sideload-only build. Do not publish to Play. See THIRD_PARTY.md for binary provenance and review needed before redistribution.

## Changes in 0.1.1

Setup retries extraction if the version marker is unreadable or key ARM64EC Wine files are absent. It preserves the home directory. A damaged prefix is skipped individually and its numeric ID stays reserved. This does not repair corrupted game data.

Once the default Steam executable exists, Installed Steam games reads local appmanifest files under the default Steam installation and submits numeric IDs to Steam with -applaunch. External libraries and games that have never been installed are not listed. Six synthetic manifest cases passed on the host. Real Steam execution is unverified.

## Changes in 0.1.2

Installed Steam games lets you store a resolution and DXVK limit for each numeric Steam app ID. This applies when starting Steam through that entry. The global configuration stays intact.

FSR 1 is experimental. The GLES renderer samples each window with a 12-tap adaptation of AMD EASU and applies RCAS to the composed screen. Select a lower guest resolution than the display to upscale. The option affects the entire guest desktop and can cost GPU time. See 0.1.3 for revised defaults.

Host checks covered GLSL syntax, output sizing, file validation, archive contents and synthetic Steam manifests. The test environment had no ADB devices. No change in frame rate, GPU use, temperature or battery life is established.

## Changes in 0.1.3

On first launch after upgrading, Lite switches to a 1280×720 guest, enables FSR 1 and disables adaptive output. The Android renderer targets a centred 1920×1080 surface at 16:9. Wider displays have side bars. Individual game engines may choose their own internal resolution. Thermal scaling is optional and selects 1600×900 at moderate thermal status and 1280×720 at severe or higher. Android thermal protection remains active at all times.

The post-processing path draws the scene once and allocates only one framebuffer for a single effect. If the experimental shaders cause visual issues, disable FSR on the home screen and start a new session. The output sizing and file tests run on a host computer. Device performance remains unmeasured.

## Changes in 0.1.4

The ARM64EC prefix uses Windows 10 Pro compatibility, build 19043. The Lite launcher adds a bottom taskbar, clock and left-aligned Start menu. The Wine desktop uses dark controls, blue title bars and an original blue wallpaper. A readable custom wallpaper takes priority. Start is on the Android home screen and stays out of fullscreen Windows sessions. This is a Wine environment without Microsoft Windows or Explorer shell binaries.

The Actions workflow includes a prerelease job for pushed v-prefixed tags. Review third-party redistribution terms and configure stable signing before distributing builds. The repository does not contain any private signing keys.

### Steam startup troubleshooting (0.1.17)

Steam sessions now request normal Wine services and start with Steam's installation directory as the working directory. This addresses two possible causes of the reported `Failed to load steamui.dll` error, but it is not a confirmed device fix. Use **Steam troubleshooting** to check for the DLL and start a diagnostic session. You can review the bounded private Wine log on returning to the launcher. Review logs for private data before sharing. If the DLL is missing, use **Run Steam setup again** with the existing installation directory. Do not uninstall or delete the environment.

Phone optimisation also offers session-local brightness and keep-awake controls, plus an optional 30 FPS DXVK ceiling when Android Battery Saver is active at launch. This never raises a lower game limit or changes the display refresh rate. Android continues to manage thermal and battery protections. No physical battery savings have been measured.

### Steam safe-mode launch and log tail (0.1.18, preference in 0.1.19, client file report in 0.1.20, wider client search in 0.1.22, Wine log hint in 0.1.23, host test script in 0.1.24, Steam folder and free storage in troubleshooting in 0.1.25, package folder state in 0.1.26, full-source compile check in 0.1.27, log tail edge case in 0.1.28)

**Steam troubleshooting** now also offers **Safe-mode launch**. It starts Steam with `-cef-disable-sandbox -cef-disable-gpu`, because Steam's Chromium UI sandbox and GPU process are common Wine failure points, and it keeps the diagnostic Wine log enabled. Disabling the sandbox weakens browser isolation, so use safe mode to test whether Steam starts, not as the everyday way to browse the store. If safe mode is what makes Steam start, **Configure → Steam safe mode** applies it to every Steam and Steam game launch without diagnostic logging; it stays off by default.

Steam troubleshooting also reports whether `steamclient.dll` and `steamwebhelper.exe` are present, empty or missing, without treating optional files as proof Steam works. The bounded private Wine log now keeps the most recent lines instead of stopping at the bound, marking where earlier lines were omitted. A long diagnostic session therefore still ends with the failure it was started to capture. Neither change is a confirmed device fix; Steam startup on the Pixel 8a still needs physical testing.

Run the host tests locally with `bash tests/host.sh` (JDK 17), and compile every app Java source without Gradle with `bash tests/compile_check.sh` (needs an Android platform jar; set `ANDROID_JAR` if it is not in the default place). It runs every host test, including the diagnostic log tail, and checks that the version in `build.gradle`, the launcher header and this README agree.
