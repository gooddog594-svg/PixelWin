package com.winlator.cmod.core;

import java.io.File;
import java.util.function.BooleanSupplier;

// Output paths are relative to the directory used to extract each bundled package.
public final class RuntimeFiles {
    private RuntimeFiles() {}

    public enum Component {
        FEX("libwow64fex.dll", "libarm64ecfex.dll"),
        DXVK("system32/d3d11.dll", "syswow64/d3d9.dll"),
        WRAPPER("usr/lib/libvulkan_wrapper.so", "usr/share/vulkan/icd.d/wrapper_icd.aarch64.json"),
        DESKTOP("home/xuser/.wine/drive_c/windows/winhandler.exe",
                "home/xuser/.wine/drive_c/windows/wfm.exe");

        private final String[] paths;

        Component(String... paths) {
            this.paths = paths;
        }

        public String missing(File root) {
            for (String path : paths) {
                File file = new File(root, path);
                if (!file.isFile() || file.length() == 0 || !file.canRead()) return path;
            }
            return null;
        }

        // Only let callers record a version after extraction AND output checks succeed.
        public boolean ensure(File root, boolean changed, String archive, BooleanSupplier extract) {
            if (!changed && missing(root) == null) return false;
            boolean success = extract.getAsBoolean();
            String path = missing(root);
            if (!success || path != null) {
                String detail = path == null ? "" : "\nMissing, empty or unreadable: " + path;
                throw new IllegalStateException("Could not install " + archive + "." + detail
                        + "\nCheck free space and run Check runtime archive in the launcher.");
            }
            return true;
        }
    }
}
