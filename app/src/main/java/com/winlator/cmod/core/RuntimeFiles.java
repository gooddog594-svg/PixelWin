package com.winlator.cmod.core;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

// Output paths are relative to the directory used to extract each bundled package.
public final class RuntimeFiles {
    private RuntimeFiles() {}

    // These lengths are for the stock packages in the pinned Cmod archive only.
    static final class Output {
        final String member;
        final long bytes;
        Output(String member,long bytes) {
            this.member=member;
            this.bytes=bytes;
        }
        String issue(File file) {
            if (Files.isSymbolicLink(file.toPath())) return "linked file";
            if (!file.exists()) return "missing";
            if (!file.isFile()) return "not a file";
            if (!file.canRead()) return "unreadable";
            if (file.length()==0) return "empty";
            return file.length()==bytes ? null : "expected "+bytes+" bytes, found "+file.length();
        }
    }

    public enum Component {
        FEX("FEX", "fexcore/fexcore-2507.tzst",
            new Output("libwow64fex.dll",4526080), new Output("libarm64ecfex.dll",5644288)),
        DXVK("DXVK", "dxwrapper/dxvk-1.10.1.tzst",
            new Output("system32/d3d11.dll",3145742), new Output("syswow64/d3d9.dll",3272718)),
        WRAPPER("Graphics", "graphics_driver/wrapper.tzst",
            new Output("usr/lib/libvulkan_wrapper.so",27317184),
            new Output("usr/share/vulkan/icd.d/wrapper_icd.aarch64.json",140)),
        DESKTOP("Desktop", "container_pattern_common.tzst",
            new Output("home/xuser/.wine/drive_c/windows/winhandler.exe",61376),
            new Output("home/xuser/.wine/drive_c/windows/wfm.exe",259072));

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
        // to the prior missing-file checks. Report changed sizes on explicit review.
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

    public static String bundledIssues(File image,File environment) {
        List<String> problems=new ArrayList<>();
        for(Component component:Component.values())for(Output output:component.outputs) {
            String problem=output.issue(component.target(image,environment,output));
            if(problem!=null)problems.add(component.label+" · "+output.member+" — "+problem);
        }
        return String.join("\n",problems);
    }
}
