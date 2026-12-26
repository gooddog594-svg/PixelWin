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
        for(String[] sample:new String[][]{
            {"CANNOT LINK EXECUTABLE \"/private/wine\": library \"libmissing.so\" not found: needed by /private/bin","libmissing.so"},
            {"dlopen failed: library \"/private/libplugin.so.2\" not found","libplugin.so.2"},
            {"wine: error while loading shared libraries: libhost.so: cannot open shared object file","libhost.so"},
            {"err:module:import_dll Library missing.dll (which is needed by C:/private/Steam.exe) not found","missing.dll"},
            {"wine: failed to open \"C:/private/Steam.exe\": c0000034","Steam.exe"},
            {"ShellExecuteEx failed: The system cannot find the file specified.","shell did not name it"},
            {"err:module:import_dll Library \"C:/private/Client UI.dll\" not found","Client UI.dll"},
            {"Failed to load steamui.dll","steamui.dll"},
            {"No space left on device","Storage"},
            {"random account private details","code 19"}}){
            LaunchMonitor.start(new ProcessBuilder("sh","-c","printf '%s' \"$1\" >&2; exit 19","sh",sample[0]),messages::add).waitFor();
            String notice=messages.poll(5,TimeUnit.SECONDS);
            if(notice==null || !notice.contains(sample[1]) || notice.contains("private"))throw new AssertionError(sample[1]+" "+notice);
        }
        String multiple="err:module:import_dll Library steamclient.dll (which is needed by C:/private/Steam.exe) not found\n"
                +"err:module:import_dll Library gameoverlay.dll (which is needed by C:/private/Steam.exe) not found\r"
                +"wine: failed to open \"C:/private/Steam.exe\": c0000135";
        LaunchMonitor.start(new ProcessBuilder("sh","-c","printf '%s' \"$1\" >&2; exit 23","sh",multiple),messages::add).waitFor();
        String combined=messages.poll(5,TimeUnit.SECONDS);
        if(combined==null || !combined.contains("steamclient.dll") || !combined.contains("gameoverlay.dll")
                || !combined.contains("c0000135") || combined.contains("private"))throw new AssertionError(combined);
        // An incomplete line on one pipe must never swallow the other pipe's output.
        String both="printf '%s' 'err:module:import_dll Library ' >&2; "
            +"head -c 200000 /dev/zero; echo; "
            +"echo 'err:module:import_dll Library fromOutput.dll (which is needed by C:/private/Steam.exe) not found'; "
            +"echo 'fromError.dll (which is needed by C:/private/Steam.exe) not found' >&2; exit 9";
        var split=LaunchMonitor.start(new ProcessBuilder("sh","-c",both),messages::add);
        if(!split.waitFor(5,TimeUnit.SECONDS))throw new AssertionError("blocked non-debug output");
        String detail=messages.poll(5,TimeUnit.SECONDS);
        if(detail==null || !detail.contains("fromOutput.dll") || !detail.contains("fromError.dll")
            || detail.contains("private") || !detail.contains("code 9"))throw new AssertionError(detail);
        System.out.println("Split Wine error, simultaneous output, privacy and ordinary launch draining passed");
        var debug=new LinkedBlockingQueue<String>();
        var noisy=LaunchMonitor.start(new ProcessBuilder("sh","-c","head -c 200000 /dev/zero >&2; echo >&2; echo final >&2; exit 9"),
                messages::add,debug::add);
        if(!noisy.waitFor(5,TimeUnit.SECONDS) || messages.poll(5,TimeUnit.SECONDS)==null
                || debug.remove().length()!=4096 || !debug.remove().equals("final"))throw new AssertionError("blocked stderr");
        var evidence=new LaunchMonitor.Evidence();
        var log=new LinkedBlockingQueue<String>();
        var quiet=LaunchMonitor.start(new ProcessBuilder("sh","-c",
                "head -c 200000 /dev/zero; echo; echo done; echo 'wine: could not load kernel32.dll, status c0000135' >&2"),
                messages::add,log::add,evidence);
        if(!quiet.waitFor(5,TimeUnit.SECONDS))throw new AssertionError("blocked stdout");
        var first=log.poll(3,TimeUnit.SECONDS);
        var second=log.poll(3,TimeUnit.SECONDS);
        var third=log.poll(3,TimeUnit.SECONDS);
        var lines=java.util.List.of(first,second,third);
        if(!lines.contains("done") || lines.stream().noneMatch(line->line.length()==4096)
                || !evidence.summary().contains("kernel32.dll") || !messages.isEmpty())
            throw new AssertionError("deferred timeout evidence");
        if(!new LaunchMonitor.Evidence().summary().isEmpty())throw new AssertionError("cross-launch leak");
        System.out.println("Bounded stdout, stderr and isolated no-window evidence passed");
        System.out.println("Native and Wine failures, no raw paths, bounded stderr and diagnostic forwarding passed");
        System.out.println("Missing executable, failed exit and normal exit passed");
    }
}
