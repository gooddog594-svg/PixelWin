import com.winlator.cmod.core.RuntimeFiles.Component;
import java.nio.file.*;
import java.util.Comparator;
import java.util.function.BooleanSupplier;

public class RuntimeFilesTest {
    private static void expectFailure(Path dir, BooleanSupplier extract, String message) {
        try {
            Component.FEX.ensure(dir.toFile(), true, "test.tzst", extract);
            throw new AssertionError("Failed extraction marked installed");
        } catch (IllegalStateException failure) {
            if (!failure.getMessage().contains(message)) throw new AssertionError(failure);
        }
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("runtime component");
        try {
            Path x86 = dir.resolve("libwow64fex.dll");
            Path arm = dir.resolve("libarm64ecfex.dll");
            Files.writeString(x86, "x86");
            Files.createFile(arm);
            expectFailure(dir, () -> true, "libarm64ecfex.dll");
            boolean repaired = Component.FEX.ensure(dir.toFile(), false, "test.tzst", () -> {
                try { Files.writeString(arm, "arm"); return true; }
                catch (Exception e) { throw new AssertionError(e); }
            });
            if (!repaired) throw new AssertionError("Missing files must override a cached version");
            if (Component.FEX.ensure(dir.toFile(), false, "test.tzst", () -> {
                throw new AssertionError("Healthy packages should be left alone");
            })) throw new AssertionError("Unnecessary version update");
            expectFailure(dir, () -> false, "test.tzst");
            if (!Component.FEX.ensure(dir.toFile(), true, "test.tzst", () -> true))
                throw new AssertionError("Version change must extract");
            for (Component component : Component.values()) {
                for (int i=0; i<3; i++) {
                    String path = component.missing(dir.toFile());
                    if (path == null) break;
                    Path output = dir.resolve(path);
                    Files.createDirectories(output.getParent());
                    Files.writeString(output, "ok");
                }
                if (component.missing(dir.toFile()) != null) throw new AssertionError(component);
            }
            System.out.println("Cached, partial, failed and repaired runtime package checks passed");
        } finally {
            try (var files = Files.walk(dir)) {
                for (Path p : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }
}
