import com.winlator.cmod.core.Transfer;
import java.nio.file.*;
import java.io.*;
import java.net.*;
import java.util.*;
public class TransferTest {
    static URL server(int code,String range,String body,String request)throws Exception{
        return new URL(null,"https://test.invalid/runtime",new URLStreamHandler(){
            protected URLConnection openConnection(URL url){
                return new HttpURLConnection(url){
                    public void connect(){}
                    public void disconnect(){}
                    public boolean usingProxy(){return false;}
                    public int getResponseCode(){
                        if(!Objects.equals(request,getRequestProperty("Range")))throw new AssertionError();
                        return code;
                    }
                    public String getHeaderField(String name){return range;}
                    public InputStream getInputStream(){return new ByteArrayInputStream(body.getBytes());}
                };
            }
        });
    }
    static URL refusedRange(int secondCode,String body,long length)throws Exception{
        return new URL(null,"https://test.invalid/retry",new URLStreamHandler(){
            int attempts;
            protected URLConnection openConnection(URL url){
                int attempt=++attempts;
                if(attempt>2)throw new AssertionError("unbounded retry");
                return new HttpURLConnection(url){
                    public void connect(){}
                    public void disconnect(){}
                    public boolean usingProxy(){return false;}
                    public int getResponseCode(){
                        if(!Objects.equals(getRequestProperty("Range"),attempt==1?"bytes=1-":null))
                            throw new AssertionError("range on fresh request");
                        return attempt==1?416:secondCode;
                    }
                    public long getContentLengthLong(){return length;}
                    public InputStream getInputStream(){return new ByteArrayInputStream(body.getBytes());}
                };
            }
        });
    }
    static void resumeTests(File dst)throws Exception{
        String sha="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
        Path part=Path.of(dst+".partial");
        Files.writeString(dst.toPath(),"old");
        try{Transfer.resume(server(200,null,"a",null),dst,3,sha,n->{});throw new AssertionError();}
        catch(EOFException expected){}
        try{Transfer.resume(server(206,"bytes 0-1/3","bc","bytes=1-"),dst,3,sha,n->{});throw new AssertionError();}
        catch(IOException expected){}
        if(!Files.readString(part).equals("a")||!Files.readString(dst.toPath()).equals("old"))throw new AssertionError();
        Transfer.resume(server(206,"bytes 1-2/3","bc","bytes=1-"),dst,3,sha,n->{});
        if(!Files.readString(dst.toPath()).equals("abc"))throw new AssertionError();
        Files.writeString(part,"x");
        Transfer.resume(server(200,null,"abc","bytes=1-"),dst,3,sha,n->{});
        try{Transfer.resume(server(200,null,"bad",null),dst,3,sha,n->{});throw new AssertionError();}
        catch(IOException expected){}
        if(Files.exists(part)||!Files.readString(dst.toPath()).equals("abc"))throw new AssertionError();
        Files.writeString(dst.toPath(),"old");
        Files.writeString(part,"a");
        for(URL source:new URL[]{refusedRange(416,"",0),refusedRange(503,"",0),refusedRange(200,"abcd",4)}){
            try{Transfer.resume(source,dst,3,sha,n->{});throw new AssertionError("bad restart");}
            catch(IOException expected){}
            if(!Files.readString(part).equals("a")||!Files.readString(dst.toPath()).equals("old"))
                throw new AssertionError("lost previous download");
        }
        Transfer.resume(refusedRange(200,"abc",3),dst,3,sha,n->{});
        if(Files.exists(part)||!Files.readString(dst.toPath()).equals("abc"))throw new AssertionError();
        Files.createSymbolicLink(part,dst.toPath());
        try{Transfer.resume(server(200,null,"bad",null),dst,3,sha,n->{});throw new AssertionError("linked partial");}
        catch(IOException expected){if(!expected.getMessage().contains("regular file"))throw expected;}
        if(!Files.readString(dst.toPath()).equals("abc"))throw new AssertionError("changed target");
        Files.delete(part);
        System.out.println("HTTP 416 recovery, bounded retry, response size and partial preservation passed");
        System.out.println("Interrupted, malformed range, resume, full restart and invalid digest passed");
    }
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
        File steamFile=Transfer.steamCache(dir);
        if(!steamFile.getName().equals("steam-7d365453.exe"))throw new AssertionError();
        File saved=new File(steamFile+".partial");
        if(!Transfer.steamProgress(dir).isEmpty())throw new AssertionError();
        try(RandomAccessFile file=new RandomAccessFile(saved,"rw")){
            if(!Transfer.steamProgress(dir).isEmpty())throw new AssertionError();
            file.setLength(Transfer.STEAM_BYTES/2);
            if(!Transfer.steamProgress(dir).contains("50% saved"))throw new AssertionError();
            file.setLength(Transfer.STEAM_BYTES);
            if(!Transfer.steamProgress(dir).contains("verification pending"))throw new AssertionError();
            file.setLength(Transfer.STEAM_BYTES+1);
            if(!Transfer.steamProgress(dir).isEmpty())throw new AssertionError();
            file.setLength(1);
        }
        Files.move(saved.toPath(),steamFile.toPath());
        Files.createSymbolicLink(saved.toPath(),steamFile.toPath());
        if(!Transfer.steamProgress(dir).isEmpty())throw new AssertionError();
        Files.delete(saved.toPath());
        Files.delete(steamFile.toPath());
        resumeTests(dst);
        File cache=new File(dir,"installer");
        String digest="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
        URL offline=server(503,null,"",null);
        Transfer.installer(offline,cache,dst,3,digest,n->{});
        Files.writeString(dst.toPath(),"old");
        try{Transfer.installer(server(200,null,"a",null),cache,dst,3,digest,n->{});throw new AssertionError();}
        catch(EOFException expected){}
        if(!Files.readString(dst.toPath()).equals("old"))throw new AssertionError();
        Transfer.installer(server(206,"bytes 1-2/3","bc","bytes=1-"),cache,dst,3,digest,n->{});
        Files.delete(dst.toPath());
        Transfer.installer(offline,cache,dst,3,digest,n->{});
        if(!Transfer.matches(dst,3,digest))throw new AssertionError();
        Files.writeString(cache.toPath(),"bad");
        Files.writeString(dst.toPath(),"old");
        try{Transfer.installer(offline,cache,dst,3,digest,n->{});throw new AssertionError();}
        catch(IOException expected){}
        if(!Files.readString(dst.toPath()).equals("old"))throw new AssertionError();
        Files.delete(cache.toPath());
        System.out.println("Installer reuse, interruption, resume, offline restore and damaged cache passed");
        boolean[] selected={true};
        try {
            Transfer.installer(server(200,null,"abc",null),cache,dst,3,digest,
                bytes->{if(bytes==3)selected[0]=false;},()->selected[0]);
            throw new AssertionError("download crossed environments");
        } catch(IOException stopped){if(!stopped.getMessage().contains("drive changed"))throw stopped;}
        if(!Files.readString(dst.toPath()).equals("old") || !Transfer.matches(cache,3,digest))
            throw new AssertionError("old target changed or lost good cache");
        selected[0]=true;
        try {
            Transfer.copy(new ByteArrayInputStream("abc".getBytes()),dst,3,digest,
                n->selected[0]=false,()->selected[0]);
            throw new AssertionError("import crossed environments");
        } catch(IOException stopped){if(!stopped.getMessage().contains("drive changed"))throw stopped;}
        if(!Files.readString(dst.toPath()).equals("old"))throw new AssertionError("wrong import target");
        File linked=new File(dir,"linked-setup");
        Files.createSymbolicLink(linked.toPath(),dst.toPath());
        try {Transfer.installer(offline,cache,linked,3,digest,n->{});throw new AssertionError("linked setup replaced");}
        catch(IOException stopped){if(!stopped.getMessage().contains("SteamSetup.exe"))throw stopped;}
        if(!Files.isSymbolicLink(linked.toPath()))throw new AssertionError("link removed");
        Files.delete(linked.toPath());
        selected[0]=true;
        Transfer.installer(offline,cache,dst,3,digest,n->{},()->selected[0]);
        if(!Transfer.matches(dst,3,digest))throw new AssertionError("offline retry failed");
        Files.delete(cache.toPath());
        System.out.println("Stale download and copy stopped, linked installer preserved and verified cache reused");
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
        if(!Transfer.steamInstallerIssue(dst).contains("wrong size"))throw new AssertionError("incorrect size");
        try(RandomAccessFile temp=new RandomAccessFile(dst,"rw")){temp.setLength(Transfer.STEAM_BYTES);}
        if(!Transfer.steamInstallerIssue(dst).contains("SHA-256"))throw new AssertionError("same-size replacement");
        Files.createSymbolicLink(cache.toPath(),dst.toPath());
        if(!Transfer.steamInstallerIssue(cache).contains("symbolic link"))throw new AssertionError("linked installer");
        Files.delete(cache.toPath());
        if(!Transfer.steamInstallerIssue(cache).contains("missing"))throw new AssertionError("missing installer");
        Files.createDirectory(cache.toPath());
        try{Transfer.installer(offline,steamFile,cache,3,digest,n->{});throw new AssertionError();}
        catch(IOException blocked){if(!blocked.getMessage().contains("SteamSetup.exe"))throw blocked;}
        Files.delete(cache.toPath());
        Files.createSymbolicLink(steamFile.toPath(),dst.toPath());
        if(!Transfer.steamCacheReport(dir).contains("linked"))throw new AssertionError("linked cache");
        try{Transfer.installer(offline,steamFile,cache,3,digest,n->{});throw new AssertionError();}
        catch(IOException blocked){if(!blocked.getMessage().contains("cache"))throw blocked;}
        Files.delete(steamFile.toPath());
        Files.writeString(steamFile.toPath(),"bad");
        if(!Transfer.steamCacheReport(dir).contains("failed file checks"))throw new AssertionError("damaged cache");
        Files.delete(steamFile.toPath());
        File staged=new File(dir,"SteamSetup.exe");
        if(!Transfer.setupReport(dir,dir).contains("C:\\SteamSetup.exe is missing"))throw new AssertionError("staged status");
        Files.createSymbolicLink(staged.toPath(),dst.toPath());
        String blocked=Transfer.setupReport(dir,dir);
        if(!blocked.contains("symbolic link") || blocked.contains("can restore"))throw new AssertionError(blocked);
        Files.delete(staged.toPath());
        System.out.println("Staged Steam installer size, link, digest and absence checks passed");
        if(args.length>0){
            byte[] steam=Files.readAllBytes(Path.of(args[0]));
            save(steam,dst,16777216,"7d3654531c32d941b8cae81c4137fc542172bfa9635f169cb392f245a0a12bcb");
            if(!Transfer.steamInstallerIssue(dst).isEmpty())throw new AssertionError(Transfer.steamInstallerIssue(dst));
            Files.copy(dst.toPath(),steamFile.toPath());
            if(!Transfer.steamCacheReport(dir).contains("Verified installer cached"))throw new AssertionError();
            Files.delete(dst.toPath());
            Transfer.installer(offline,steamFile,dst,Transfer.STEAM_BYTES,Transfer.STEAM_HASH,n->{});
            if(!Transfer.steamInstallerIssue(dst).isEmpty())throw new AssertionError("offline restore");
            String fromCache=Transfer.setupReport(dir,dir);
            if(!fromCache.contains("is missing") || !fromCache.contains("Verified installer cached"))
                throw new AssertionError(fromCache);
            Files.delete(steamFile.toPath());
            Files.copy(dst.toPath(),staged.toPath());
            if(!Transfer.setupReport(dir,dir).contains("verified. Setup can reuse this copy"))throw new AssertionError("staged reuse");
            Files.delete(staged.toPath());
            System.out.println("Verified Valve cache restored a missing installer offline");
            System.out.println("Valve installer passed the pre-launch verification");
            save(steam,dst,16777216,null);
        }
        Files.delete(dst.toPath());Files.delete(dir.toPath());
        System.out.println("Transfer, checksum, size, PE and atomic replacement checks passed");
    }
}
