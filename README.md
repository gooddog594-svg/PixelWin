# PixelWin 0.1.90-dev · experimental ARM64 build

For Steam module errors open **Steam DLL recovery**. Check `steamui.dll` and `bin\FileSystem_stdio.dll`. **Retry direct** starts Steam once with its folders added to Wine’s search path and diagnostics enabled. For missing files, back up saves and use **Run setup** in the existing installation folder.

Android 14+ development fork of Winlator Cmod aimed at Pixel 8a. Runs locally. No root, remote desktop, subscription, Windows ISO or separate PC is required for Lite setup. The launcher is tested on an Android 17 emulator without ARM guest libraries. A physical Pixel 8a, Wine, Steam sign-in and game launches still need device testing. Do not rely on the preview for important files or Steam credentials.

## If PixelWin or Steam will not start

1. Select **Check startup files**. The check verifies the saved archive and lists missing, empty or damaged startup files. A full archive check can take a moment. **Copy report** copies a summary without raw logs or game titles.
2. If offered, choose **Repair PixelWin Lite**. When the existing runtime directories and version are intact, PixelWin can restore individual Wine and Linux startup files from the verified archive. Missing directories may require full setup. Keep a backup of important saves.
3. Look in the **Steam** section below **Local game saves** for the detected path and any `steam.exe` or `steamui.dll` file problem. PixelWin checks x86 and x64 headers and identifies mixed 32-bit and 64-bit copies of the client and its adjacent UI DLL. A mismatch pauses automatic launch. You can still try a trusted client manually to finish updating. Linked DLLs are skipped during startup checks. If the desktop opens but Steam is missing, use **Search C: for Steam** or **Find Steam in other environments**. Choose the folder containing the installed `steam.exe`. You can paste a quoted Windows folder or executable path up to 32 folders below C: without launch options. The downloaded `SteamSetup.exe` is only the installer.
4. Open **Last startup warning → Retry with logs**. Retrying Steam setup verifies the installer again and may download it. Retrying a game checks its installation and mapped drive first. The diagnostic run uses the virtual desktop and replaces the selected environment’s Wine log.
5. After returning, open **View last Wine debug log** for missing DLL names and file errors. Check **Steam troubleshooting** for update failures. Review private details before sharing any logs.

Wine log summaries also recognise loader errors for Windows programs and DLLs. An access error, a missing entry point and a DLL that failed to initialise have different causes. A named executable can be the program affected by a missing dependency. Check the surrounding log lines before replacing files.

After first boot, **Check startup files** checks eight stock FEX, DXVK, Vulkan and desktop files by size and SHA-256. Custom component settings skip this comparison. If **Repair files** appears first, review those six startup files and run the check again after repair. When available, choose **Repair components** to review the affected files. Back up custom edits first. Confirming **Restore** replaces only the listed files from the verified local archive. Graphics wrapper files are shared across environments. Missing parent folders, links and changes during review stop the repair. All replacements are verified before installation. Each file is replaced separately. If interrupted, check again to see what remains.

**Check startup files** also compares six installed Wine and Linux files against their original SHA-256 checksums when the current Lite runtime passes the basic file checks. If a same-size file changed, review the list and select **Repair files → Restore** to use the verified local archive. This replaces custom edits to those files. Save custom changes separately first.

## Local game saves

Close the game first. In Lite choose **Local game saves → Back up**, select a folder and choose a private location in Android’s file picker. PixelWin checks the files in the ZIP, then reads back the exported document and compares its SHA-256 digest. Use **Check or restore** to review a backup without changing files. The review also checks for conflicting file and folder names, unsupported Windows names and damaged file data. Confirm **Restore** to create a missing save folder in the selected environment. PixelWin refuses to replace existing folders and checks that the ZIP still matches what you reviewed.

This covers individual local folders in `users/xuser/Saved Games`, `users/xuser/Documents/My Games` and the selected Steam client’s `userdata/<account>/<app>/remote`. For Steam restores the same account folder must already exist. No Steam Cloud operations are performed. Linked folders, other save locations, game installs, settings outside the chosen folder and empty directories are excluded. Maximum 4,096 files, 16 levels and 256 MiB per backup. ZIPs are unencrypted and may include account numbers and private save data. Keep originals until you check the backup. If a broken runtime leaves the local environment intact, **Back up saves before repair** is available from setup.

## Recovering a download or Steam location

For a damaged archive, open **Check runtime archive → Choose file** to use a local copy of `Winlator-Cmod-v13.1.1.apk`. PixelWin verifies it before replacing the stored file. An interrupted replacement also appears in **Check startup files**, even when the old archive is damaged.

If the server refuses a saved download offset (HTTP 416), PixelWin retries once from the beginning. A fresh runtime download can use about 700 MB. A wrong response size or failed second request leaves the previous partial file in place until a new response is accepted. The complete download still needs to pass SHA-256 verification.

The startup countdown shows the environment number and Steam path. If a different copy becomes the preferred client during the countdown, PixelWin stays in the launcher. When a selected Steam installation disappears or its selection file becomes unreadable, automatic Steam startup pauses. **Search C: for Steam** checks Steam’s `SteamExe` and `SteamPath` entries in the current Wine user registry before the folder scan. Valid matches are labelled **Wine registry**. **Find Steam in other environments** also checks each compatible environment for registered copies. Select an environment to review the suggested location, then press **Save** only if you recognise the installation. If PixelWin has no usable client, open **Steam troubleshooting → Review** to inspect any registered copies before reinstalling. Select a trusted folder yourself. A stale entry or a different drive cannot redirect automatic startup. **Use once** keeps your previous selection. To reset it, open **Choose Steam location → Use automatic**.

## Interrupted startup

Before switching Wine environments, PixelWin checks the destination C: drive. It can repair a broken C: link. If an existing file or directory blocks the link, the previous home stays selected in Wine and the conflicting data stays in place. Back up that environment before making changes.

Lite records the current startup step separately for each Windows environment. If Android closes the process before an application window appears, PixelWin can show the last saved step in **Last startup warning** and pauses automatic launch once. The time shown records when the last step began, measured from launch. It does not identify the cause. A regular exit or the first application window clears the pending step.

## Early launch errors

If Wine exits with a nonzero code during the first minute, PixelWin checks standard output and standard error for a recognised native library or Wine file error. Open **Last startup warning** to see the code and a filename when available. Quoted DLL paths are reduced to the filename. If Windows reports a missing file or path through ShellExecute without identifying it, PixelWin says so. Specific loader errors take priority. Ordinary launches discard raw lines. A diagnostic launch can still write a private Wine log. Review it before sharing.

## Steam shortcuts and launch recovery

Pinned games use the currently selected Windows environment. A missing shortcut record shows a message so you can pin the game again. If Lite setup or repair is required, tap the shortcut again after completion.

The game list and pinned shortcuts recognise mixed-case manifest filenames. If a game goes missing, check the reported drive, manifest or game folder. Reconnect storage before rescanning. If Steam moves between selection and startup, PixelWin stops and asks you to check its location. If setup stalls, **Resume Steam setup** remains available after a desktop, installer or WebHelper window appears. PixelWin clears the reminder when it has seen a Steam client window and a frame in a matching session and the selected client and UI library pass file checks. This does not verify sign-in. You can also dismiss the reminder manually.

## Developer checks

With runtime checks enabled, the emulator restores all eight verified components, then repairs a one-byte change in `winhandler.exe`. The x86 emulator uses XZ copies of the four original tar streams to test file selection, validation and replacement. It cannot test ARM Zstd loading or run the Windows desktop.

The emulator checks Steam discovery and the selected installation on a 1080 × 2400 display at 420 dpi. It also covers the longer setup and recovery flows on a taller test layout. The emulator job uses a separate test APK signed only for the disposable emulator. It creates a synthetic environment with an interrupted Steam setup, a registry suggestion and two game records. UI automation checks the review dialog, saved location, reminder dismissal, cold start and game library rescan. The test data contains no runnable guest code. The test APK is never included in the app download.

The optional **Steam recovery endurance** workflow runs three serial batches in English, Turkish and Japanese JVM locales. Each batch tests 760 disconnects and uses a fresh child JVM per cycle. It cycles through all three supported save roots, checks offline and interrupted restores, verifies the restored bytes, then confirms later progress cannot be overwritten. The child publishes its startup record before a 1.6-second offline interval. The parent checks the saved stage and delayed error separately from the JVM startup time. Allow around 70 minutes for a full run. No Steam account, game files or network drives are used.

Use `PW_SAVE_LIMITS=1 bash tests/host.sh` to check 256 MiB and 4,096-file backups with a 48 MiB Java heap. The optional runtime check includes these tests.

The host suite runs 30 Steam recovery cycles. Use `PW_RECOVERY_SAMPLE=1 bash tests/host.sh` for another 100 delayed cycles in each of the three locales, or select both runtime and recovery options on the Android workflow. These checks require two distinct DLL names from different output streams on opposite sides of the interruption, without the private directory name. For an extended check on Linux, run `PW_CYCLES=2880 PW_PAUSE_MS=3000 bash tests/host.sh`. It uses synthetic files, cycles between three Wine homes, disconnects and restores a mapped drive, and checks saved data. The pause is in milliseconds per drive disconnect.

Run `bash tests/host.sh` with JDK 17 on Linux. Pass the pinned runtime APK as an optional argument for the full and compact archive tests. Enable the runtime check in the manual APK workflow to inspect the upstream archives and Valve installer without executing them. The separate launcher job exercises setup and diagnostics on Android 17.

## Changes in 0.1.20-dev

Open **Installed Steam games** and search by part of a title or app ID. Select a game, tick **Show in favourites** and save. Favourites appear first the next time you open the list. **Favourites only** hides other games. These preferences stay on this device.

## Changes in 0.1.19-dev

The game library identifies up to eight damaged Steam installation records by drive and filename. Let Steam finish updating before you rescan. PixelWin leaves the records in place.

Steam troubleshooting records whether a Windows app drew a window and whether PixelWin recognised a Steam client, setup or WebHelper window class in the last Steam session. These are local flags per environment. A generic Wine window can appear before Steam and recognition cannot confirm a successful sign-in. PixelWin does not store window titles for this check. Recognised file hints can remain visible here even if Wine showed a window and exited normally. **Clear last Steam session details** removes this summary. The local Wine log and startup warning are separate.

Steam troubleshooting shows the detected Windows folder, file sizes and available phone storage. Automatic Steam startup pauses for a pending setup or missing or empty UI library. You can still open Steam manually to complete updates. Dismissing a setup reminder leaves the installer and games in place.

## Changes in 0.1.18

If Steam setup finishes preparing while PixelWin is in the background, tap **Resume Steam setup** to verify the installer again and open it. In a Steam game profile, choose **Use global settings for all options** and save to clear overrides. Cancel discards unsaved changes.

## Steam recovery

**Check startup files** reports whether PixelWin can restore the verified Steam installer from its local cache. If a setup is pending, it also checks for a missing `C:\SteamSetup.exe`. A copy of this report includes the last session’s window status and updater result. It omits Wine module names and game folders.

After an interrupted installer download, use **Resume Steam download**. Saved progress is shared across environments and may disappear if Android clears the app cache. PixelWin checks the installer before running it, even when the full download is already saved.

When importing a Windows program or a saved installer, PixelWin checks that the same environment is still selected when Android returns the file. If the selection changed, reopen the picker from the intended environment.

With no selected client or with setup pending, **Steam troubleshooting** shows the status of `C:\SteamSetup.exe` and whether a cached installer is available when needed. A working Steam client does not need the installer to stay in place.

PixelWin rechecks the Windows drive before installing a downloaded or imported program and again before launch. If it changes, select the correct environment and retry. An already verified installer in the shared cache can still be used offline. A linked destination is left alone.

**Use a saved SteamSetup.exe** checks a local installer against the same pinned Valve hash as the download before replacing the installer. Steam still needs internet for updates. If no window opens, PixelWin can show up to five recent Wine file errors from the first minute. Check the listed filenames before reinstalling anything. After a diagnostic launch, **View last Wine debug log** summarises common errors locally. Hints may refer to other programs in the session. Choose **Show log** to inspect the last 64 KiB.

## Quick graphics presets

After setup, choose Low load for a 960×540 guest, 720p output ceiling and 30 FPS DXVK cap with FSR off. Balanced and Detail use a 720p guest with FSR on. All three enable thermal scaling and replace global graphics settings. Individual game overrides still apply. These are experimental targets.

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

Lite selects the Bionic Linux userspace, Proton 9 ARM64EC, FEXCore 2507, DXVK 1.10.1 and system Vulkan wrapper. The Cmod engine also has Box64 and x86-64 Proton paths. DXVK frame limits can also be selected individually. These are requested limits. No measured frame rates are claimed. Android manages CPU scheduling and thermal protection.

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

For optional upstream validation, pass a local SteamSetup.exe path to TransferTest and run `python3 tests/runtime.py /path/to/Winlator-Cmod-v13.1.1.apk` with zstd installed. These checks inspect files only. The Actions workflow builds on push, pull request or manual dispatch and caches Gradle dependencies. 

The minimum API is 34. The inherited target API 28 permits guest execution from private storage and may cause Android compatibility warnings. The Google Play expiry lint rule is excluded for this sideload-only build. Do not publish to Play. See THIRD_PARTY.md for binary provenance and review needed before redistribution.

## Changes in 0.1.1

Setup retries extraction if the version marker is unreadable or key ARM64EC Wine files are absent. It preserves the home directory. A damaged prefix is skipped individually and its numeric ID stays reserved. This does not repair corrupted game data.

Once the default Steam executable exists, Installed Steam games reads local appmanifest files under the default Steam installation and submits numeric IDs to Steam with -applaunch. Additional libraries can appear when their Windows drives are mapped and their game folders are accessible. Six synthetic manifest cases passed on the host. Real Steam execution is unverified.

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

### Steam safe-mode launch (0.1.47, preference in 0.1.49)

The launcher now also offers **Steam safe-mode launch** next to Steam troubleshooting. It starts Steam with `-cef-disable-sandbox -cef-disable-gpu`, because Steam's Chromium UI sandbox and GPU process are common Wine failure points, and it keeps the diagnostic Wine log enabled. Disabling the sandbox weakens browser isolation, so use safe mode to test whether Steam starts, not as the everyday way to browse the store. If safe mode is what makes Steam start, **Configure → Steam safe mode** applies it to every Steam and Steam game launch without diagnostic logging; it stays off by default.

Safe mode is not a confirmed device fix; Steam startup on the Pixel 8a still needs physical testing.
