package com.winlator.cmod.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Read-only checks for Lite's bundled runtime. Reports contain fixed labels, never raw logs. */
public final class StartupCheck {
    private StartupCheck() {}

    static final String PROTON = "opt/proton-9.0-arm64ec/";
    private static final String[] REQUIRED = {
        PROTON + "bin/wine", PROTON + "bin/wineserver",
        PROTON + "lib/wine/i386-windows/ntdll.dll",
        PROTON + "lib/wine/aarch64-windows/ntdll.dll",
        "usr/lib/libevshim.so", "usr/lib/libandroid-sysvshm.so"
    };

    // Uncompressed lengths in the pinned 13.1.1 runtime, checked by tests/runtime.py.
    private static final long[] SIZE = {15800, 3471656, 843776, 1769472, 14560, 22272};

    public static long expectedSize(String path) {
        for (int i = 0; i < REQUIRED.length; i++) if (REQUIRED[i].equals(path)) return SIZE[i];
        throw new IllegalArgumentException(path);
    }

    public static String[] requiredFiles() { return REQUIRED.clone(); }

    static String problem(File file, String relative) {
        if (!file.isFile()) return "missing";
        if (!file.canRead()) return "unreadable";
        if (file.length() == 0) return "empty";
        if (file.length() != expectedSize(relative)) return "wrong size (" + file.length() + " bytes)";
        if (relative.startsWith(PROTON + "bin/") && !file.canExecute()) return "not executable";
        return null;
    }

    // Hashing is reserved for explicit checks and repairs on a background worker.
    static String integrityProblem(File file, String relative) {
        String issue = problem(file, relative);
        if (issue != null) return issue;
        if (Files.isSymbolicLink(file.toPath())) return "linked file";
        String expected;
        switch (relative) {
            case "usr/lib/libandroid-sysvshm.so":
                expected = "ad5d81bf4e0c053f1eef36008318d2a82e26a17133fece1e2bdf3b1e827d2765"; break;
            case "usr/lib/libevshim.so":
                expected = "b1ee8d485adafb1766d9b3d3a394fdb5f0cfb96d4410d847dedd96c96b2e763e"; break;
            case "opt/proton-9.0-arm64ec/bin/wine":
                expected = "6a033729202b424267d286649a029ad897d48164301645bdcb120eec9f8fdafd"; break;
            case "opt/proton-9.0-arm64ec/bin/wineserver":
                expected = "3479531b766d9914a4b17abe04f5e68bfa743376637b437ea38fa322e52a463c"; break;
            case "opt/proton-9.0-arm64ec/lib/wine/i386-windows/ntdll.dll":
                expected = "c207c41654834d08e39c0c6c231830dfb8cec27397e43298d93fdd57b15a39af"; break;
            case "opt/proton-9.0-arm64ec/lib/wine/aarch64-windows/ntdll.dll":
                expected = "baff65b1cdb17815a75de7c8cd78c291b605e5bbf41ed5c08c5f599a552f96b0"; break;
            default: throw new IllegalArgumentException(relative);
        }
        try {
            return Transfer.matches(file, expectedSize(relative), expected) ? null : "SHA-256 mismatch";
        } catch (Exception unavailable) {
            return "could not verify";
        }
    }

    public static String integrityIssues(File image) {
        List<String> problems = new ArrayList<>();
        for (String path : REQUIRED) {
            String issue = integrityProblem(new File(image, path), path);
            if (issue != null) problems.add("/" + path + " — " + issue);
        }
        return String.join("\n", problems);
    }

    public static String runtimeIssues(File image) {
        List<String> problems = new ArrayList<>();
        for (String path : REQUIRED) {
            String issue = problem(new File(image, path), path);
            if (issue != null) problems.add("/" + path + " — " + issue);
        }
        return String.join("\n", problems);
    }

    public static long savedBytes(File pack) {
        File partial = new File(pack.getPath() + ".partial");
        if (!Files.isRegularFile(partial.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return 0;
        long length = partial.length();
        return length <= RuntimePack.FULL ? length : 0;
    }

    public static String archiveStatus(File pack, String hash) {
        long bytes = savedBytes(pack);
        String progress = bytes == 0 ? "" : bytes == RuntimePack.FULL
                ? "Download complete. Resume Lite setup to verify the file."
                : "Download interrupted · " + (100 * bytes / RuntimePack.FULL) + "% saved. Resume Lite setup.";
        if (!pack.isFile()) return bytes > 0 ? progress : "Runtime archive not installed. Start Lite setup.";
        try {
            if (RuntimePack.verify(pack, hash))
                return "Runtime archive verified · " + (RuntimePack.compactSize(pack) ? "compact" : "full");
        } catch (Exception ignored) {
            return "Cannot read runtime archive. Check storage and retry setup.";
        }
        return "Runtime archive failed verification. Replace it through Lite setup or Check runtime archive."
                + (progress.isEmpty() ? "" : "\n" + progress);
    }

    private static String mapping(File prefix, File drive) {
        File link = new File(prefix, "dosdevices/c:");
        try {
            File devices = link.getParentFile();
            if (Files.isSymbolicLink(devices.toPath()) || (devices.exists() && !devices.isDirectory()))
                return "C: blocked. Expected a local folder at .wine/dosdevices. Back up this environment before repair.";
            if (Files.isSymbolicLink(link.toPath())) {
                if (link.isDirectory() && Files.isSameFile(link.toPath(), drive.toPath())) return "C: linked";
                return "C: link needs repair on next launch.";
            }
            if (link.exists()) return "A file or folder blocks .wine/dosdevices/c:. Back up the environment.";
            return "C: link will be created on launch.";
        } catch (IOException | SecurityException unavailable) {
            return "Could not check the C: link.";
        }
    }

    public static String inspect(File image, File environment, boolean bundled, boolean firstBoot) {
        return inspect(image,environment,bundled,firstBoot,false);
    }

    public static String inspect(File image, File environment, boolean bundled, boolean firstBoot, boolean pendingSetup) {
        StringBuilder out = new StringBuilder();
        if (image.isDirectory()) {
            String issues = runtimeIssues(image);
            out.append(issues.isEmpty() ? "Wine and host libraries · required files present"
                    : "Windows runtime needs attention\n" + issues);
        } else {
            out.append("Windows runtime not installed.");
        }
        if (environment == null) return out.append("\nNo Windows environment selected.").toString();
        if (!LiteRecovery.usable(environment))
            return out.append("\nSaved environment incomplete. Use Repair PixelWin Lite.").toString();

        File prefix = new File(environment, ".wine");
        File drive = new File(prefix, "drive_c");
        File windows = new File(drive, "windows");
        out.append("\n").append(mapping(prefix, drive));
        if (firstBoot) {
            out.append("\nExtra Windows components are installed at first launch.");
        } else if (bundled) {
            List<String> missing = new ArrayList<>();
            collect(missing, RuntimeFiles.Component.FEX, new File(windows,"system32"), "FEX");
            collect(missing, RuntimeFiles.Component.DXVK, windows, "DXVK");
            collect(missing, RuntimeFiles.Component.WRAPPER, image, "Graphics");
            for (String filename : new String[]{"winhandler.exe","wfm.exe"}) {
                File app = new File(windows, filename);
                if (!app.isFile() || !app.canRead() || app.length() == 0) missing.add("Desktop · " + filename);
            }
            out.append(missing.isEmpty() ? "\nBundled Windows components · files present"
                    : "\nLaunch the desktop to retry bundled setup\n" + String.join("\n", missing));
        } else {
            out.append("\nCustom component selection · bundled checks skipped.");
        }
        out.append("\n\nSteam · ").append(SteamLibrary.clientSummary(drive));
        String registered=SteamLibrary.registryAdvice(drive);
        if(!registered.isEmpty())out.append("\n").append(registered);
        File installer = new File(drive, "SteamSetup.exe");
        if (pendingSetup || installer.exists() || Files.isSymbolicLink(installer.toPath())) {
            String issue = Transfer.steamInstallerIssue(installer);
            out.append("\n").append(issue.isEmpty() ? "SteamSetup.exe verified · installer only" : issue);
        }
        return out.toString();
    }

    private static void collect(List<String> issues, RuntimeFiles.Component component, File path, String label) {
        String file = component.missing(path);
        if (file != null) issues.add(label + " · " + file);
    }
}
