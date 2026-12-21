package com.winlator.cmod.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;

public final class WineDrive {
    private WineDrive() {}

    public static void ensureC(File root) {
        Path prefix = root.toPath().resolve(".wine");
        Path drive = prefix.resolve("drive_c");
        Path devices = prefix.resolve("dosdevices");
        Path link = devices.resolve("c:");
        try {
            if (!Files.isDirectory(drive)) throw new IOException("Missing .wine/drive_c. Repair the Windows environment.");
            if (!Files.exists(devices, LinkOption.NOFOLLOW_LINKS)) Files.createDirectory(devices);
            if (!Files.isDirectory(devices, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Expected a local directory at .wine/dosdevices.");
            if (Files.isSymbolicLink(link)) {
                if (Files.isDirectory(link) && Files.isSameFile(link, drive)) return;
                Path temp = devices.resolve(".c-" + java.util.UUID.randomUUID());
                Files.createSymbolicLink(temp, Paths.get("../drive_c"));
                try {
                    Files.move(temp, link, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } finally { Files.deleteIfExists(temp); }
            } else if (Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("An existing file or folder blocks .wine/dosdevices/c: and was left untouched.");
            } else {
                Files.createSymbolicLink(link, Paths.get("../drive_c"));
            }
            if (!Files.isSameFile(link, drive)) throw new IOException("C: does not point to .wine/drive_c.");
        } catch (IOException | SecurityException e) {
            throw new IllegalStateException("Cannot map Wine C: at .wine/dosdevices/c: — " + e.getMessage(), e);
        }
    }
}
