import com.winlator.cmod.core.WineDrive;
import java.nio.file.*;

public class WineDriveTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("wine drive");
        try {
            Path home = Files.createDirectories(root.resolve("home"));
            Path active = Files.createDirectory(home.resolve("xuser"));
            Path first = home.resolve("xuser-1"), second = home.resolve("xuser-2");
            Files.createDirectories(first.resolve(".wine/drive_c/windows"));
            WineDrive.activate(first.toFile(), "xuser");
            WineDrive.activate(first.toFile(), "xuser");
            try {
                WineDrive.activate(second.toFile(), "xuser");
                throw new AssertionError("Invalid selection");
            } catch (IllegalStateException expected) {}
            if (!Files.isSameFile(active, first)) throw new AssertionError("Lost previous selection");
            Files.createDirectories(second.resolve(".wine/drive_c/windows"));
            Path blocked=Files.createDirectories(second.resolve(".wine/dosdevices")).resolve("c:");
            Files.writeString(blocked,"keep me");
            try {
                WineDrive.activate(second.toFile(),"xuser");
                throw new AssertionError("activated with a blocked C: drive");
            } catch (IllegalStateException expected) {
                if(!expected.getMessage().contains("dosdevices/c:"))throw expected;
            }
            if(!Files.isSameFile(active,first) || !Files.readString(blocked).equals("keep me"))
                throw new AssertionError("failed C: switch changed active home");
            Files.delete(blocked);
            Files.createSymbolicLink(blocked,Paths.get("../missing"));
            WineDrive.activate(second.toFile(), "xuser");
            if(!Files.isSameFile(blocked,second.resolve(".wine/drive_c")))
                throw new AssertionError("switch did not repair C:");
            System.out.println("Blocked C: preserved active home and broken C: recovered on switch");
            if (!Files.isSameFile(active, second)) throw new AssertionError("Failed to switch");
            Files.delete(active);
            Files.createDirectory(active);
            Files.writeString(active.resolve("saves"), "keep");
            try {
                WineDrive.activate(first.toFile(), "xuser");
                throw new AssertionError("Replaced unsaved data");
            } catch (IllegalStateException expected) {}
            if (!Files.readString(active.resolve("saves")).equals("keep")) throw new AssertionError();
            System.out.println("Home activation, switching, failed selection and save preservation passed");
            Path drive = root.resolve(".wine/drive_c");
            Path link = root.resolve(".wine/dosdevices/c:");
            expectFailure(root);
            Files.createDirectories(drive);
            Files.writeString(drive.resolve("Steam.exe"), "marker");
            WineDrive.ensureC(root.toFile());
            WineDrive.ensureC(root.toFile());
            if (!Files.readString(link.resolve("Steam.exe")).equals("marker")) throw new AssertionError();
            for (String bad : new String[]{"../missing", ".."}) {
                Files.delete(link);
                Files.createSymbolicLink(link, Paths.get(bad));
                WineDrive.ensureC(root.toFile());
                if (!Files.isSameFile(link, drive)) throw new AssertionError();
            }
            Files.delete(link);
            Path shared=Files.createDirectory(root.resolve("Shared Files"));
            Path other=Files.createDirectory(root.resolve("Other"));
            Path d=link.resolveSibling("d:");
            Path e=link.resolveSibling("e:");
            Files.writeString(e,"keep");
            WineDrive.sync(root.toFile(),java.util.Map.of("D",shared.toFile(),"E",other.toFile(),"C",other.toFile()));
            if(!Files.isSameFile(d,shared)||!Files.isSameFile(link,drive))throw new AssertionError();
            WineDrive.sync(root.toFile(),java.util.Map.of("d",other.toFile()));
            if(!Files.isSameFile(d,other))throw new AssertionError();
            WineDrive.sync(root.toFile(),java.util.Map.of());
            if(Files.isSymbolicLink(d)||!Files.readString(e).equals("keep")||!Files.exists(shared))throw new AssertionError();
            Files.delete(link);
            System.out.println("Shared drive creation, replacement, removal and reserved drive checks passed");
            Files.writeString(link, "preserve");
            expectFailure(root);
            if (!Files.readString(link).equals("preserve")) throw new AssertionError();
            Files.delete(link);
            Files.createDirectory(link);
            expectFailure(root);
            if (!Files.isDirectory(link, LinkOption.NOFOLLOW_LINKS)) throw new AssertionError();
            System.out.println("Missing prefix, creation, repeat launch, broken and wrong targets, file and directory preservation passed");
        } finally {
            try (var paths=Files.walk(root)) {
                for (Path p:paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }
    static void expectFailure(Path root) {
        try { WineDrive.ensureC(root.toFile()); throw new AssertionError(); }
        catch (IllegalStateException expected) { if (!expected.getMessage().contains("dosdevices")) throw expected; }
    }
}
