import com.winlator.cmod.core.SaveBackup;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public final class SaveBackupTest {
    interface Operation {void run() throws IOException;}
    static void reject(Operation f)throws Exception{
        try{f.run();throw new AssertionError("unexpected save operation");}
        catch(IOException expected){}
    }
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static void makeZip(File file,String key,String... names)throws Exception{
        try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(file))){
            out.putNextEntry(new ZipEntry("PixelWin-save-v1.txt"));
            out.write(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            for(String name:names){
                out.putNextEntry(new ZipEntry("data/"+name));
                out.write(1);
            }
        }
    }
    // Run with PW_SAVE_LIMITS=1 on a small heap. Keep the data off the heap.
    static void boundaries(File from,File to,File archive)throws Exception{
        String key="Saved Games/Large";
        Path source=Files.createDirectories(from.toPath().resolve("users/xuser/"+key));
        Path file=source.resolve("slot.dat");
        byte[] block=new byte[16384];
        new Random(42).nextBytes(block);
        try(OutputStream out=new BufferedOutputStream(Files.newOutputStream(file))){
            for(int i=0;i<16384;i++){
                block[0]=(byte)i;
                out.write(block);
            }
        }
        SaveBackup.Summary full=SaveBackup.create(from,key,archive);
        check(full.files==1 && full.bytes==(256L<<20),"maximum size");
        SaveBackup.restore(to,archive,full);
        check(Files.mismatch(file,to.toPath().resolve("users/xuser/"+key+"/slot.dat"))==-1,"large save bytes");
        Files.write(file,new byte[]{1},StandardOpenOption.APPEND);
        reject(()->SaveBackup.create(from,key,archive));
        Files.delete(file);
        String[] entries=new String[4097];
        for(int i=0;i<entries.length;i++)entries[i]="profile/slot"+i;
        makeZip(archive,"Saved Games/Count",Arrays.copyOf(entries,4096));
        SaveBackup.Summary count=SaveBackup.inspect(archive);
        check(count.files==4096 && count.bytes==4096,"maximum file count");
        SaveBackup.restore(to,archive,count);
        try(var files=Files.list(to.toPath().resolve("users/xuser/Saved Games/Count/profile"))){
            check(files.count()==4096,"missing restored files");
        }
        makeZip(archive,"Saved Games/Too many",entries);
        reject(()->SaveBackup.inspect(archive));
        System.out.println("Verified 256 MiB streaming restore and 4096 entries, rejected both above the limit");
    }
    public static void main(String[] args)throws Exception{
        Path temp=Files.createTempDirectory("save-test");
        try {
            Path source=Files.createDirectory(temp.resolve("source"));
            File from=source.toFile();
            File to=Files.createDirectory(temp.resolve("destination")).toFile();
            String key="Saved Games/Café 東京";
            Path src=Files.createDirectories(source.resolve("users/xuser/"+key));
            Path data=Files.createDirectories(src.resolve("slot 1")).resolve("progress.sav");
            byte[] bytes=new byte[123456];
            new Random(123).nextBytes(bytes);
            Files.write(data,bytes);
            Files.createFile(src.resolve("blank"));
            Files.createDirectories(source.resolve("users/xuser/Documents/My Games/Other"));
            Path steam=Files.createDirectories(source.resolve("Steam"));
            Files.write(steam.resolve("steam.exe"),SteamTest.fixture(false));
            Path remote=Files.createDirectories(steam.resolve("UserData/1234/10/Remote"));
            Files.writeString(remote.resolve("one.sav"),"kept");
            Files.writeString(remote.getParent().resolve("config.cfg"),"outside");
            Files.createDirectories(steam.resolve("UserData/1234/config"));
            String game="Steam/1234/10/remote";
            List<String> keys=SaveBackup.folders(from);
            check(keys.size()==3 && keys.containsAll(List.of(key,game,"Documents/My Games/Other")),"save roots "+keys);
            File archive=temp.resolve("save.zip").toFile();
            SaveBackup.Summary report=SaveBackup.create(from,key,archive);
            check(report.files==2 && report.bytes==bytes.length && report.folder.equals(key),"incorrect summary");
            check(report.sameArchive(SaveBackup.inspect(archive)),"round trip");
            try(InputStream checkFile=new FileInputStream(archive)){
                check(report.matches(checkFile),"output verification");
            }
            check(!report.matches(new ByteArrayInputStream(bytes)),"unrelated output");
            reject(()->SaveBackup.restore(from,archive,report));
            SaveBackup.restore(to,archive,report);
            Path restored=to.toPath().resolve("users/xuser/"+key+"/slot 1/progress.sav");
            check(Arrays.equals(bytes,Files.readAllBytes(restored)),"restore content");
            Files.writeString(restored,"newer");
            reject(()->SaveBackup.restore(to,archive,report));
            check("newer".equals(Files.readString(restored)),"overwrote existing files");
            Files.createSymbolicLink(src.resolve("linked"),data);
            reject(()->SaveBackup.create(from,key,archive));
            Files.delete(src.resolve("linked"));
            SaveBackup.Summary steamReport=SaveBackup.create(from,game,archive);
            check(steamReport.files==1 && steamReport.bytes==4,"included Steam account files");
            reject(()->SaveBackup.restore(to,archive,steamReport));
            Path original=Files.move(remote,remote.resolveSibling("original"));
            SaveBackup.restore(from,archive,steamReport);
            check(Files.readString(original.resolve("one.sav")).equals("kept")
                && Files.readString(original.resolveSibling("remote/one.sav")).equals("kept"),"Steam saves");
            try(RandomAccessFile changed=new RandomAccessFile(archive,"rw")){changed.setLength(36);}
            reject(()->SaveBackup.inspect(archive));
            reject(()->SaveBackup.restore(to,archive,report));
            for(String unsafe:new String[]{"..",".","CON","Aux.txt","LPT1.dat","bad\u202e.sav","値".repeat(86),"bad\\name","nested/../bad","/file","two//parts","C:foo","trailing."}){
                makeZip(archive,key,unsafe);
                reject(()->SaveBackup.inspect(archive));
            }
            makeZip(archive,"Steam/1234/config/remote","valid");
            reject(()->SaveBackup.inspect(archive));
            makeZip(archive,key,"File.sav","file.sav");
            reject(()->SaveBackup.inspect(archive));
            for(String[] split:new String[][]{
                    {"slot","slot/game"},{"slot/game","slot"},{"slot/game","SLOT"},
                    {"slot/a","Slot/b"},{"fıle.sav","FILE.SAV"},{"a/slot/one","a/Slot/two"}}){
                makeZip(archive,"Saved Games/Blocked",split);
                reject(()->SaveBackup.inspect(archive));
            }
            makeZip(archive,"Saved Games/Blocked","slot/one","slot/two");
            Path target=to.toPath().resolve("users/xuser/Saved Games");
            SaveBackup.Summary ready=SaveBackup.inspect(archive);
            SaveBackup.checkDestination(to,ready);
            try(var files=Files.list(target)){check(files.count()==1,"partial save visible");}
            Files.createSymbolicLink(target.resolve("Blocked"),src);
            reject(()->SaveBackup.checkDestination(to,ready));
            check(Files.isSymbolicLink(target.resolve("Blocked")),"replaced existing link");
            makeZip(archive,key,"a/".repeat(15)+"last");
            check(SaveBackup.inspect(archive).files==1,"allowed depth");
            makeZip(archive,key,"a/".repeat(16)+"last");
            reject(()->SaveBackup.inspect(archive));
            if("1".equals(System.getenv("PW_SAVE_LIMITS")))boundaries(from,to,archive);
            System.out.println("Save ZIP round trip, scope, broken archives, collision and recovery checks passed");
        } finally {
            try(var files=Files.walk(temp)){
                for(Path file:files.sorted(Comparator.reverseOrder()).toList())Files.delete(file);
            }
        }
    }
}
