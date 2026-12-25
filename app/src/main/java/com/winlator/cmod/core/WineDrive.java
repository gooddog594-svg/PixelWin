package com.winlator.cmod.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;

public final class WineDrive {
    private WineDrive() {}

    private static void replaceLink(Path link, Path target) throws IOException {
        if (!Files.isSymbolicLink(link)) {
            Files.createSymbolicLink(link, target);
            return;
        }
        Path temp = link.resolveSibling(".pixelwin-" + java.util.UUID.randomUUID());
        Files.createSymbolicLink(temp, target);
        try {
            Files.move(temp, link, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp); }
    }

    // Wine uses home/xuser, while the launcher inspects home/xuser-<id>.
    // Verify the destination before switching so a failed launch retains the old home.
    public static void activate(File selected, String user) {
        Path target = selected.toPath();
        Path link = target.resolveSibling(user);
        try {
            if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)
                    || !Files.isDirectory(target.resolve(".wine/drive_c/windows")))
                throw new IOException("Missing Windows folder in " + target.getFileName());
            // Wine must be able to reach this drive before we replace the previous home.
            ensureC(selected);
            if (Files.isSymbolicLink(link) && Files.isDirectory(link) && Files.isSameFile(link, target)) return;
            if (!Files.isSymbolicLink(link) && Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isDirectory(link, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("A file blocks home/" + user + ". It was left intact.");
                // A fresh image may contain an empty home placeholder. Never delete its contents.
                try { Files.delete(link); }
                catch (DirectoryNotEmptyException e) {
                    throw new IOException("Existing data in home/" + user + " was left intact. Check the selected environment.");
                }
            }
            replaceLink(link, target.getFileName());
            if (!Files.isSameFile(link, target)) throw new IOException("Wrong active Windows folder.");
        } catch (IOException | SecurityException e) {
            throw new IllegalStateException("Cannot select " + target.getFileName() + ": " + e.getMessage(), e);
        }
    }

    // Keep configured links in place until their replacements are ready.
    public static void sync(File root, java.util.Map<String, File> configured) {
        ensureC(root);
        Path devices = root.toPath().resolve(".wine/dosdevices");
        java.util.Map<String, Path> targets = new java.util.LinkedHashMap<>();
        targets.put("z:", root.toPath().toAbsolutePath().resolve("../..").normalize());
        for (java.util.Map.Entry<String, File> entry : configured.entrySet()) {
            String letter = entry.getKey().toLowerCase(java.util.Locale.ROOT);
            if (!letter.matches("[abd-y]") || !entry.getValue().isAbsolute()) continue;
            targets.put(letter + ":", entry.getValue().toPath());
        }
        try {
            for (java.util.Map.Entry<String, Path> entry : targets.entrySet()) {
                Path link = devices.resolve(entry.getKey());
                Path target = entry.getValue();
                if (Files.isSymbolicLink(link)) {
                    if (Files.readSymbolicLink(link).equals(target)) continue;
                    replaceLink(link, target);
                } else if (!Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
                    Files.createSymbolicLink(link, target);
                }
            }
            // Stop exposing folders removed in the drive settings.
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(devices)) {
                for (Path path : entries) {
                    String name = path.getFileName().toString();
                    if (name.matches("[abd-z]:") && !targets.containsKey(name) && Files.isSymbolicLink(path))
                        Files.deleteIfExists(path);
                }
            }
        } catch (IOException | SecurityException e) {
            throw new IllegalStateException("Cannot update Wine drive links: " + e.getMessage(), e);
        }
    }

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
                replaceLink(link, Paths.get("../drive_c"));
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
