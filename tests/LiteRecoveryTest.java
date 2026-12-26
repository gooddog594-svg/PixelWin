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
            Files.delete(base.resolve(".container"));
            if(LiteRecovery.usable(root))throw new AssertionError();
            long size=699660031L;
            if(LiteRecovery.requiredSpace(true,size,100)!=size+64000000L-100
                || LiteRecovery.requiredSpace(false,size,0)!=5000000000L
                || LiteRecovery.requiredSpace(false,size,size+1)!=5000000000L)throw new AssertionError();
            long cached=LiteRecovery.requiredSpace(false,size,size);
            if(cached!=5000000000L-size)throw new AssertionError("cached runtime budget");
            LiteRecovery.checkSpace(cached,cached);
            try{
                LiteRecovery.checkSpace(cached-515000001,cached);
                throw new AssertionError("low storage accepted");
            }catch(java.io.IOException low){
                if(!LiteRecovery.failureMessage(low).equals("Free another 516 MB and retry."))
                    throw new AssertionError("unhelpful storage error");
            }
            if(!LiteRecovery.failureMessage(new java.io.EOFException()).contains("ended unexpectedly")
                || !LiteRecovery.failureMessage(new java.io.FileNotFoundException("steamui.dll")).contains("steamui.dll"))
                throw new AssertionError("file error detail lost");
            System.out.println("Recovery eligibility and storage checks passed");
        } finally {
            try(var files=Files.walk(base)){
                for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.delete(p);
            }
        }
    }
}
