import com.winlator.cmod.core.StartupCheck;
import java.io.File;
import java.nio.file.*;
import java.util.Comparator;

public class StartupCheckTest {
    private static void contains(String report, String token) {
        if (!report.contains(token)) throw new AssertionError(token + " missing from " + report);
    }
    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("pixelwin test private");
        try {
            Path pack=root.resolve("pack.zip");
            contains(StartupCheck.archiveStatus(pack.toFile(),"invalid"),"not installed");
            Files.write(root.resolve("pack.zip.partial"),new byte[300]);
            contains(StartupCheck.archiveStatus(pack.toFile(),"invalid"),"Resume Lite setup");
            Files.writeString(pack,"damaged");
            contains(StartupCheck.archiveStatus(pack.toFile(),"invalid"),"failed verification");
            contains(StartupCheck.archiveStatus(pack.toFile(),"invalid"),"Resume Lite setup");
            Path partial=root.resolve("pack.zip.partial");
            try(var data=new java.io.RandomAccessFile(partial.toFile(),"rw")) {
                data.setLength(699660031L);
                contains(StartupCheck.archiveStatus(pack.toFile(),"invalid"),"Download complete");
                data.setLength(699660032L);
                if(StartupCheck.savedBytes(pack.toFile())!=0)throw new AssertionError("oversized partial");
            }
            Files.delete(partial);
            Files.createSymbolicLink(partial,pack);
            if(StartupCheck.savedBytes(pack.toFile())!=0)throw new AssertionError("linked partial");
            File image=root.resolve("image").toFile();
            contains(StartupCheck.inspect(image,null,true,false),"not installed");
            for(String path:StartupCheck.requiredFiles()) {
                File file=new File(image,path);
                Files.createDirectories(file.getParentFile().toPath());
                try(var data=new java.io.RandomAccessFile(file,"rw")) {
                    data.setLength(StartupCheck.expectedSize(path));
                }
                if (path.contains("/bin/")) {
                    contains(StartupCheck.runtimeIssues(image),"not executable");
                    if (!file.setExecutable(true,true)) throw new AssertionError("chmod");
                }
            }
            if(!StartupCheck.runtimeIssues(image).isEmpty())throw new AssertionError("healthy image");
            Path env=root.resolve("private name");
            Path prefix=env.resolve(".wine");
            Files.createDirectories(prefix.resolve("drive_c/windows"));
            Files.writeString(env.resolve(".container"),"{}");
            String first=StartupCheck.inspect(image,env.toFile(),true,true);
            contains(first,"first launch");
            contains(first,"No usable client");
            if(first.contains("SteamSetup.exe is missing")) throw new AssertionError("no setup pending");
            contains(StartupCheck.inspect(image,env.toFile(),true,true,true),"C:\\SteamSetup.exe is missing");
            if(first.contains("private name") || first.contains(root.toString()))throw new AssertionError(first);
            Path setting=prefix.resolve("drive_c/.pixelwin-steam-path");
            Files.writeString(setting,"C:/Private Folder/steam.exe");
            String stale=StartupCheck.inspect(image,env.toFile(),true,true);
            contains(stale,"Saved location unavailable");
            if(stale.contains("Private Folder")) throw new AssertionError(stale);
            Files.delete(setting);
            Path exe=Files.createDirectories(prefix.resolve("drive_c/Steam")).resolve("Steam.exe");
            Files.createFile(exe);
            contains(StartupCheck.inspect(image,env.toFile(),true,true),"steam.exe in standard folders · empty");
            Files.writeString(exe,"truncated");
            String damaged=StartupCheck.inspect(image,env.toFile(),true,true);
            contains(damaged,"incomplete executable header");
            if(damaged.contains(root.toString()) || damaged.contains("private name"))throw new AssertionError(damaged);
            Files.delete(exe);
            Files.writeString(prefix.resolve("dosdevices"),"keep");
            contains(StartupCheck.inspect(image,env.toFile(),true,false),"C: blocked");
            Files.delete(prefix.resolve("dosdevices"));
            Files.createSymbolicLink(prefix.resolve("dosdevices"),Paths.get("drive_c"));
            contains(StartupCheck.inspect(image,env.toFile(),true,false),"C: blocked");
            Files.delete(prefix.resolve("dosdevices"));
            Files.createDirectories(prefix.resolve("dosdevices"));
            Files.createSymbolicLink(prefix.resolve("dosdevices/c:"),Paths.get("../drive_c"));
            String installed=StartupCheck.inspect(image,env.toFile(),true,false);
            contains(installed,"C: linked");
            contains(installed,"FEX");
            contains(installed,"DXVK");
            for(String part:new String[]{"wfm.exe","winhandler.exe","libwow64fex.dll","libarm64ecfex.dll",
                    "system32/d3d11.dll","syswow64/d3d9.dll","libvulkan_wrapper.so","wrapper_icd.aarch64.json"})
                contains(installed,part+" — missing");
            Path desktop=prefix.resolve("drive_c/windows");
            Files.writeString(desktop.resolve("wfm.exe"),"bad");
            Files.createFile(desktop.resolve("winhandler.exe"));
            String components=StartupCheck.inspect(image,env.toFile(),true,false);
            contains(components,"wfm.exe — expected 259072 bytes, found 3");
            contains(components,"winhandler.exe — empty");
            if(components.contains(root.toString()))throw new AssertionError(components);
            Files.delete(desktop.resolve("wfm.exe"));
            Files.createSymbolicLink(desktop.resolve("wfm.exe"),desktop.resolve("winhandler.exe"));
            contains(StartupCheck.inspect(image,env.toFile(),true,false),"wfm.exe — linked file");
            if(StartupCheck.inspect(image,env.toFile(),false,false).contains("wfm.exe"))
                throw new AssertionError("bundled checks on custom environment");
            contains(StartupCheck.inspect(image,env.toFile(),false,false),"Custom component");
            System.out.println("Offline startup, archive, component, permission and privacy checks passed");
        } finally {
            try(var paths=Files.walk(root)){
                for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);
            }
        }
    }
}
