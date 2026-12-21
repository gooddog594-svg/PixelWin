import com.winlator.cmod.core.WineDrive;
import java.nio.file.*;

public class WineDriveTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("wine drive");
        try {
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
