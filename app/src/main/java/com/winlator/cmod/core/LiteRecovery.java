package com.winlator.cmod.core;

import java.io.File;

public final class LiteRecovery {
    private LiteRecovery() {}
    public static boolean usable(File root) {
        return root != null && new File(root, ".container").length() > 0
                && new File(root, ".wine/drive_c/windows").isDirectory();
    }

    public static boolean candidate(File root, String wineVersion) {
        return "proton-9.0-arm64ec".equals(wineVersion) && usable(root);
    }

    // Persist only in the Activity's instance state while the document picker is open.
    // Android may recreate the Activity or the user may switch environments externally.
    public static String importDestination(File root, int id, int request) {
        if (id<=0 || root==null) return null;
        try {
            java.nio.file.Path home=root.toPath();
            java.nio.file.Path prefix=home.resolve(".wine");
            java.nio.file.Path drive=prefix.resolve("drive_c");
            if(java.nio.file.Files.isSymbolicLink(home) || java.nio.file.Files.isSymbolicLink(prefix)
                    || !usable(root))return null;
            java.nio.file.attribute.BasicFileAttributes info=java.nio.file.Files.readAttributes(
                drive,java.nio.file.attribute.BasicFileAttributes.class,java.nio.file.LinkOption.NOFOLLOW_LINKS);
            if(!info.isDirectory())return null;
            Object key=info.fileKey();
            return request+"/"+id+"/"+(key==null ? drive.toRealPath().toString() : key.toString());
        } catch(java.io.IOException | SecurityException unavailable) {
            return null;
        }
    }

    public static long requiredSpace(boolean archiveOnly, long full, long partial) {
        long budget = archiveOnly ? full + 64000000L : 5000000000L;
        return budget - (partial >= 0 && partial <= full ? partial : 0);
    }
}
