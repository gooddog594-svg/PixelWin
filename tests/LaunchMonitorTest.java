import com.winlator.cmod.core.LaunchMonitor;
import java.util.concurrent.*;

public class LaunchMonitorTest {
    public static void main(String[] args) throws Exception {
        var messages = new LinkedBlockingQueue<String>();
        try {
            LaunchMonitor.start(new ProcessBuilder("./missing-wine-test"), messages::add);
            throw new AssertionError("Missing executable started");
        } catch (java.io.IOException expected) {
            if (!messages.remove().contains("./missing-wine-test")) throw new AssertionError();
        }
        LaunchMonitor.start(new ProcessBuilder("sh", "-c", "exit 17"), messages::add).waitFor();
        String failure = messages.poll(5, TimeUnit.SECONDS);
        if (failure == null || !failure.contains("code 17")) throw new AssertionError(failure);
        LaunchMonitor.start(new ProcessBuilder("sh", "-c", "exit 0"), messages::add).waitFor();
        if (messages.poll(1, TimeUnit.SECONDS) != null) throw new AssertionError("False warning");
        System.out.println("Missing executable, failed exit and normal exit passed");
    }
}
