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

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("pixelwin repair ");
        try {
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
