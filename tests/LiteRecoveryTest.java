import com.winlator.cmod.core.LiteRecovery;
import java.nio.file.*;
import java.util.Comparator;

public class LiteRecoveryTest {
    public static void main(String[] args) throws Exception {
        Path base=Files.createTempDirectory("lite-test");
        try {
            var root=base.toFile();
            if(LiteRecovery.usable(root))throw new AssertionError();
            Files.writeString(base.resolve(".container"),"{}");
            if(LiteRecovery.usable(root))throw new AssertionError();
            Files.createDirectories(base.resolve(".wine/drive_c/windows"));
            if(!LiteRecovery.candidate(root,"proton-9.0-arm64ec")
                || LiteRecovery.candidate(root,"proton-9.0-x86_64"))throw new AssertionError();
            String original=LiteRecovery.importDestination(root,7,110);
            if(original==null || !original.equals(LiteRecovery.importDestination(root,7,110))
                || original.equals(LiteRecovery.importDestination(root,8,110))
                || original.equals(LiteRecovery.importDestination(root,7,7)))throw new AssertionError("picker identity");
            Path drive=base.resolve(".wine/drive_c"), old=base.resolve(".wine/old");
            Files.move(drive,old);
            Files.createSymbolicLink(drive,old);
            if(LiteRecovery.importDestination(root,7,110)!=null)throw new AssertionError("linked picker target");
            Files.delete(drive);
            Files.createDirectories(drive.resolve("windows"));
            if(original.equals(LiteRecovery.importDestination(root,7,110)))throw new AssertionError("replaced drive");
            Files.delete(base.resolve(".container"));
            if(LiteRecovery.importDestination(root,7,110)!=null)throw new AssertionError("removed environment");
            System.out.println("Import destination protected across switch, replacement, link and removal");
            if(LiteRecovery.usable(root))throw new AssertionError();
            long size=699660031L;
            if(LiteRecovery.requiredSpace(true,size,100)!=size+64000000L-100
                || LiteRecovery.requiredSpace(false,size,0)!=5000000000L
                || LiteRecovery.requiredSpace(false,size,size+1)!=5000000000L)throw new AssertionError();
            System.out.println("Recovery eligibility and storage checks passed");
        } finally {
            try(var files=Files.walk(base)){
                for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.delete(p);
            }
        }
    }
}
