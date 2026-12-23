import com.winlator.cmod.core.RuntimeRepair;
import com.winlator.cmod.core.StartupCheck;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class RuntimeRepairTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void write(File file, String relative) throws IOException {
        try (var data = new RandomAccessFile(file,"rw")) {
            data.setLength(StartupCheck.expectedSize(relative));
        }
        if (relative.contains("/bin/")) check(file.setExecutable(true, true));
    }

    private static void realRuntime(Path source, Path image) throws Exception {
        for (String relative : StartupCheck.requiredFiles()) {
            Path installed=image.resolve(relative);
            Files.createDirectories(installed.getParent());
            Files.copy(source.resolve(relative),installed);
            if(relative.contains("/bin/"))check(installed.toFile().setExecutable(true,true));
        }
        File root=image.toFile();
        check(StartupCheck.integrityIssues(root).isEmpty());
        check(RuntimeRepair.restoreVerified(root,(a,s,t)->{throw new AssertionError();})==0);
        for (String path : StartupCheck.requiredFiles()) {
            Path damaged=image.resolve(path);
            try (RandomAccessFile bytes=new RandomAccessFile(damaged.toFile(),"rw")) {
                int first=bytes.read();
                bytes.seek(0);
                bytes.write(first^1);
            }
            check(StartupCheck.runtimeIssues(root).isEmpty());
            check(StartupCheck.integrityIssues(root).equals("/"+path+" — SHA-256 mismatch"));
            try {
                RuntimeRepair.restoreVerified(root,(asset,stage,entries)->{
                    File copy=entries.values().iterator().next();
                    Files.copy(damaged,copy.toPath());
                    return true;
                });
                throw new AssertionError("same-size corruption accepted");
            } catch(IOException expected) { check(expected.getMessage().contains("SHA-256 mismatch")); }
            check(RuntimeRepair.restoreVerified(root,(asset,stage,entries)->{
                check(entries.size()==1);
                String base=asset.equals("imagefs.txz")?"":"opt/proton-9.0-arm64ec/";
                for(var entry:entries.entrySet()){
                    check(path.equals(base+entry.getKey()));
                    File output=entry.getValue();
                    Files.copy(source.resolve(path),output.toPath());
                    if(path.contains("/bin/"))check(output.setExecutable(true,true));
                }
                return true;
            })==1);
            check(StartupCheck.integrityIssues(root).isEmpty());
        }
        System.out.println("All six real runtime files passed same-size corruption, bad staging and selective repair checks");
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("pixelwin repair ");
        try {
            String fixtures=System.getenv("PW_RUNTIME_FIXTURES");
            if(fixtures!=null)realRuntime(Path.of(fixtures),root.resolve("stock"));
            Path image = Files.createDirectory(root.resolve("image"));
            File dir = image.toFile();
            check(!RuntimeRepair.canRepair(dir));
            for (String relative : StartupCheck.requiredFiles()) {
                Path path = image.resolve(relative);
                Files.createDirectories(path.getParent());
                write(path.toFile(), relative);
            }
            check(RuntimeRepair.restore(dir,(a,s,t)->{throw new AssertionError();}) == 0);
            Path game = Files.createDirectories(image.resolve("home/xuser-5")).resolve("save.dat");
            Files.writeString(game,"preserve me");
            String proton = "opt/proton-9.0-arm64ec/";
            Path wine = image.resolve(proton+"bin/wine");
            Path server = image.resolve(proton+"bin/wineserver");
            Path evshim = image.resolve("usr/lib/libevshim.so");
            Object original = Files.getAttribute(server,"unix:ino");
            Files.writeString(wine,"cut");
            Files.delete(evshim);
            check(StartupCheck.runtimeIssues(dir).contains("wrong size"));
            for (boolean reportedSuccess : new boolean[]{true, false}) {
                try {
                    RuntimeRepair.restore(dir, (asset,stage,files)->{
                        if (asset.equals("proton-9.0-arm64ec.txz")) {
                            write(files.get("bin/wine"),proton+"bin/wine");
                            return true;
                        }
                        return reportedSuccess;
                    });
                    throw new AssertionError("accepted incomplete repair");
                } catch (IOException expected) {
                    check(expected.getMessage().contains(reportedSuccess?"libevshim.so":"imagefs.txz"));
                }
                check(Files.readString(wine).equals("cut") && !Files.exists(evshim));
                try(var files = Files.list(root)) { check(files.count()==1); }
            }
            for (String path : StartupCheck.requiredFiles())
                if (path.endsWith("ntdll.dll")) Files.delete(image.resolve(path));
            List<String> groups = new ArrayList<>();
            RuntimeRepair.Extractor extract = (asset,stage,files)->{
                groups.add(asset);
                String base = asset.equals("imagefs.txz")?"":proton;
                for (var item : files.entrySet()) write(item.getValue(),base+item.getKey());
                return true;
            };
            check(RuntimeRepair.restore(dir,extract)==4);
            check(groups.equals(List.of("proton-9.0-arm64ec.txz","imagefs.txz")));
            check(StartupCheck.runtimeIssues(dir).isEmpty());
            check(original.equals(Files.getAttribute(server,"unix:ino")) && Files.readString(game).equals("preserve me"));
            check(wine.toFile().setExecutable(false,false));
            check(RuntimeRepair.restore(dir,extract)==1);
            check(Files.isExecutable(wine));
            Files.delete(wine);
            Files.createSymbolicLink(wine,game);
            try {
                RuntimeRepair.restore(dir,extract);
                throw new AssertionError("followed symlink");
            } catch (IOException expected) { check(expected.getMessage().contains("symbolic link")); }
            Files.delete(wine);
            Files.createDirectory(wine);
            try {
                RuntimeRepair.restore(dir,extract);
                throw new AssertionError("overwrote directory");
            } catch (IOException expected) { check(Files.isDirectory(wine)); }
            check(Files.readString(game).equals("preserve me"));
            System.out.println("Targeted runtime recovery, partial archive, two architectures and preservation checks passed");
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }
}
