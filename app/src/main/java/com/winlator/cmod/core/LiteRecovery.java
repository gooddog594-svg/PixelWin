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

    public static long requiredSpace(boolean archiveOnly, long full, long partial) {
        long budget = archiveOnly ? full + 64000000L : 5000000000L;
        return budget - (partial >= 0 && partial <= full ? partial : 0);
    }
}
