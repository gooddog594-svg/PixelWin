import com.winlator.cmod.core.EnvironmentManager;
import java.util.*;
import java.util.concurrent.*;

public class EnvironmentTest {
    public static void main(String[] args) throws Exception {
        String path = "C:\\Program Files (x86)\\Steam;C:\\Program Files (x86)\\Steam\\bin";
        var wine = EnvironmentManager.setEnvVars(new String[]{
            "WINEPATH=" + path, "WINEDLLOVERRIDES=dxgi=n,b;winemenubuilder.exe=", "EMPTY="});
        EnvironmentManager.setEnvVars(null);
        if (!wine.equals(Map.of("WINEPATH", path, "WINEDLLOVERRIDES", "dxgi=n,b;winemenubuilder.exe=", "EMPTY", ""))
                || !EnvironmentManager.getEnvVars().isEmpty()) throw new AssertionError("snapshot changed");

        ExecutorService workers = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> launches = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                String id = Integer.toString(i);
                launches.add(workers.submit(() -> {
                    for (int n = 0; n < 5000; n++) {
                        var own = EnvironmentManager.setEnvVars(new String[]{"ID=" + id, "COPY=" + id});
                        var shared = EnvironmentManager.getEnvVars();
                        if (!own.equals(Map.of("ID", id, "COPY", id)) || shared.size() != 2
                                || !shared.get("ID").equals(shared.get("COPY")))
                            throw new AssertionError("mixed process environments");
                        shared.clear();
                    }
                }));
            }
            for (Future<?> launch : launches) launch.get();
        } finally {
            workers.shutdownNow();
        }
        System.out.println("20,000 concurrent environment snapshots passed");
    }
}
