import com.winlator.cmod.core.Transfer;
import java.nio.file.*;
import java.io.*;
import java.util.*;
public class TransferTest {
    static void save(byte[] bytes, File dst, long max, String sha)throws Exception {
        Transfer.copy(new ByteArrayInputStream(bytes),dst,max,sha,n->{});
    }
    static void reject(byte[] bytes,File dst,long max,String sha)throws Exception{
        byte[] old=Files.readAllBytes(dst.toPath());
        try{save(bytes,dst,max,sha);throw new AssertionError("Bad file accepted");}
        catch(IOException expected){}
        if(!Arrays.equals(old,Files.readAllBytes(dst.toPath()))||dst.getParentFile().list().length!=1)
            throw new AssertionError("Replacement was not atomic");
    }
    public static void main(String[] args)throws Exception {
        File dir=Files.createTempDirectory("pwtest").toFile();
        File dst=new File(dir,"output");
        byte[] abc={97,98,99};
        if(args.length>1 && !Transfer.matches(new File(args[1]),699660031L,"a106e46f3da92263df269fcd1e2b4712b3a35f89e0aaa202e2b6821ab64a1fda"))throw new AssertionError("Runtime mismatch");
        save(abc,dst,3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        if(!Transfer.matches(dst,3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")||Transfer.matches(dst,3,"bad")||Transfer.matches(dst,2,"bad"))throw new AssertionError("Cache verification failed");
        reject(abc,dst,3,"bad");
        reject(abc,dst,2,"bad");
        reject(abc,dst,3,null);
        byte[] pe=new byte[128];
        pe[0]=77;pe[1]=90;pe[60]=80;
        reject(pe,dst,128,null);
        pe[80]=80;pe[81]=69;
        reject(pe,dst,128,null);
        for(int arch:new int[]{0x14c,0x8664,0xaa64}){
            pe[84]=(byte)arch;pe[85]=(byte)(arch>>>8);
            save(pe,dst,128,null);
        }
        if(args.length>0){
            byte[] steam=Files.readAllBytes(Path.of(args[0]));
            save(steam,dst,16777216,"7d3654531c32d941b8cae81c4137fc542172bfa9635f169cb392f245a0a12bcb");
            save(steam,dst,16777216,null);
        }
        Files.delete(dst.toPath());Files.delete(dir.toPath());
        System.out.println("Transfer, checksum, size, PE and atomic replacement checks passed");
    }
}
