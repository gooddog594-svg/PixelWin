import com.winlator.cmod.core.RuntimePack;
import java.nio.file.*;
import java.io.*;
import java.util.zip.*;

public class RuntimePackTest {
    public static void main(String[] args)throws Exception {
        String hash="a106e46f3da92263df269fcd1e2b4712b3a35f89e0aaa202e2b6821ab64a1fda";
        Path dir=Files.createTempDirectory("runtime-check");
        File copy=dir.resolve("pack.zip").toFile();
        try {
            Files.writeString(copy.toPath(),"incomplete");
            if(RuntimePack.verify(copy,hash))throw new AssertionError();
            if(args.length==0)return;
            Files.copy(Path.of(args[0]),copy.toPath(),StandardCopyOption.REPLACE_EXISTING);
            long saved=RuntimePack.compact(copy,hash);
            if(!RuntimePack.installed(copy) || saved<78000000 || !RuntimePack.verify(copy,hash))throw new AssertionError();
            try(ZipFile z=new ZipFile(copy)){
                if(z.size()!=57 || z.getEntry("assets/imagefs.txz")==null)throw new AssertionError();
            }
            try(RandomAccessFile bytes=new RandomAccessFile(copy,"rw")){
                bytes.seek(123456);
                int value=bytes.read();
                bytes.seek(123456);
                bytes.write(value^1);
            }
            if(RuntimePack.verify(copy,hash))throw new AssertionError("Damaged package accepted");
            System.out.println("57 assets verified, corruption rejected, saved "+saved+" bytes");
        } finally {
            Files.deleteIfExists(copy.toPath());
            Files.delete(dir);
        }
    }
}
