package com.winlator.cmod.core;

import java.io.File;
import java.nio.file.Files;
import java.util.function.BooleanSupplier;

// Output paths are relative to the directory used to extract each bundled package.
public final class RuntimeFiles {
    private RuntimeFiles() {}

    // These lengths are for the stock packages in the pinned Cmod archive only.
    static final class Output {
        final String member, digest;
        final long bytes;
        Output(String member,long bytes,String digest) {
            this.digest=digest;
            this.member=member;
            this.bytes=bytes;
        }
        String issue(File file) {
            if (Files.isSymbolicLink(file.toPath())) return "linked file";
            if (!file.exists()) return "missing";
            if (!file.isFile()) return "not a file";
            if (!file.canRead()) return "unreadable";
            if (file.length()==0) return "empty";
            if(file.length()!=bytes)return "expected "+bytes+" bytes, found "+file.length();
            try {return Transfer.matches(file,bytes,digest) ? null : "SHA-256 mismatch";}
            catch(Exception unavailable){return "could not verify";}
        }
    }

    public enum Component {
        FEX("FEX", "fexcore/fexcore-2507.tzst",
            new Output("libwow64fex.dll",4526080,
                "9e815ff454661559ec75cf190a566dc20017e4adca0833efea4ebd4ca706b83c"),
            new Output("libarm64ecfex.dll",5644288,
                "4e6ffc45a8dd2869171722df46d34cf0ae984e9308e985014fb9092ad730ce1d")),
        DXVK("DXVK", "dxwrapper/dxvk-1.10.1.tzst",
            new Output("system32/d3d11.dll",3145742,
                "491eccf036253d25d69790f2a0ac181ef8d77dbe6629c144007e7a87f66e70de"),
            new Output("syswow64/d3d9.dll",3272718,
                "bd4e0b3a91f8a45e4c8ff000238b872043fea9afa7a7ba1d82e3cd18f7d65ff7")),
        WRAPPER("Graphics", "graphics_driver/wrapper.tzst",
            new Output("usr/lib/libvulkan_wrapper.so",27317184,
                "18f69d95c14b09615b3eba1cf7b2670fdb4fdcfaaf133a3da933853bb19b1207"),
            new Output("usr/share/vulkan/icd.d/wrapper_icd.aarch64.json",140,
                "adb27bf7cad76917424a9eaee918c5f0ec755adc98c0921f78434d67f89de304")),
        DESKTOP("Desktop", "container_pattern_common.tzst",
            new Output("home/xuser/.wine/drive_c/windows/winhandler.exe",61376,
                "223da52e723670984a02247d2b32f2c2e325376c98e6dea40ef9eaca241438fc"),
            new Output("home/xuser/.wine/drive_c/windows/wfm.exe",259072,
                "b452538a5a3b2a6eea060f37c87455a83408a96d02c0424cf4576a890b07846c"));

        final String label, asset;
        final Output[] outputs;

        Component(String label,String asset,Output... outputs) {
            this.label=label;
            this.asset=asset;
            this.outputs=outputs;
        }

        // The common archive uses the active home link. A manual check must use
        // the selected environment directly even before Wine switches that link.
        File target(File image,File environment,Output output) {
            File windows=new File(environment,".wine/drive_c/windows");
            switch (this) {
                case WRAPPER: return new File(image,output.member);
                case FEX: return new File(windows,"system32/"+output.member);
                case DXVK: return new File(windows,output.member);
                case DESKTOP: return new File(windows,new File(output.member).getName());
                default: throw new AssertionError(this);
            }
        }

        // Existing, nonempty files can be custom edits. Keep automatic setup limited
        // to the prior missing-file checks. Check original sizes and digests on explicit review.
        public String missing(File root) {
            for (Output output : outputs) {
                File file = new File(root, output.member);
                if (!file.isFile() || file.length() == 0 || !file.canRead()) return output.member;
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
