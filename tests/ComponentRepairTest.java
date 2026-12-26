import com.winlator.cmod.core.ComponentRepair;
import com.winlator.cmod.core.RuntimeRepair;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class ComponentRepairTest {
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static void reject(ComponentRepair review,RuntimeRepair.Extractor extract,String reason)throws Exception{
        try {review.restore(extract);throw new AssertionError("expected refusal "+reason);}
        catch(IOException expected){check(expected.getMessage().contains(reason),expected.toString());}
    }
    private static void copy(Path components,String asset,Map<String,File> targets)throws IOException{
        for(var item:targets.entrySet()){
            Files.copy(components.resolve(asset).resolve(item.getKey()),item.getValue().toPath());
        }
    }
    private static void flip(Path path)throws Exception{
        try(RandomAccessFile file=new RandomAccessFile(path.toFile(),"rw")){
            int value=file.read();
            file.seek(0);file.write(value^1);
        }
    }

    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("component check ");
        try{
            Path root=Files.createDirectories(dir.resolve("image"));
            Path home=Files.createDirectories(root.resolve("home/xuser-7"));
            Path windows=Files.createDirectories(home.resolve(".wine/drive_c/windows"));
            Files.createDirectories(windows.resolve("syswow64"));
            Path system=Files.createDirectories(windows.resolve("system32"));
            Files.createDirectories(root.resolve("usr/lib"));
            Files.createDirectories(root.resolve("usr/share/vulkan/icd.d"));
            Path desktop=windows.resolve("wfm.exe");
            Files.writeString(desktop,"edited");
            Path other=Files.createDirectories(root.resolve("home/xuser-8/.wine/drive_c/windows"));
            Files.writeString(other.resolve("wfm.exe"),"untouched");
            Files.createSymbolicLink(root.resolve("home/xuser"),root.resolve("home/xuser-8"));
            Path save=Files.writeString(home.resolve("game.sav"),"kept");
            File image=root.toFile(), env=home.toFile();
            ComponentRepair first=ComponentRepair.inspect(image,env);
            check(first.available() && first.includesSharedGraphics() && first.report().lines().count()==8,"review");
            check(!first.matches(image,other.toFile()) && !first.report().contains(dir.toString()),"wrong home or private path");
            reject(first,(asset,stage,items)->false,"Could not read");
            reject(first,(asset,stage,items)->true,"missing");
            Files.writeString(desktop,"another edit");
            reject(first,(a,b,c)->{throw new AssertionError("changed file extracted");},"changed after review");
            Files.delete(system);
            Files.createSymbolicLink(system,other);
            ComponentRepair linked=ComponentRepair.inspect(image,env);
            check(!linked.available() && linked.report().contains("linked folder"),"linked system folder");
            reject(linked,(a,b,c)->true,"unavailable");
            Files.delete(system);
            Files.createDirectory(system);
            ComponentRepair next=ComponentRepair.inspect(image,env);
            reject(next,(asset,stage,items)->{
                for(var item:items.values())Files.writeString(item.toPath(),"corrupt");
                return true;
            },"Cannot restore");
            check("another edit".equals(Files.readString(desktop)),"partial restore");
            String source=System.getenv("PW_RUNTIME_FIXTURES");
            if(source!=null){
                Path components=Path.of(source,"components");
                reject(next,(asset,stage,items)->{
                    copy(components,asset,items);
                    if(asset.endsWith("common.tzst"))Files.writeString(desktop,"edited during extraction");
                    return true;
                },"changed after review");
                check(!Files.exists(system.resolve("libwow64fex.dll")),"partial restore on conflict");
                RuntimeRepair.Extractor extract=(asset,stage,items)->{copy(components,asset,items);return true;};
                ComponentRepair correct=ComponentRepair.inspect(image,env);
                check(correct.restore(extract)==8,"full restore");
                check(ComponentRepair.inspect(image,env).report().isEmpty(),"not healthy");
                for(Path file:new Path[]{desktop,windows.resolve("winhandler.exe"),system.resolve("d3d11.dll"),
                        windows.resolve("syswow64/d3d9.dll"),system.resolve("libwow64fex.dll"),system.resolve("libarm64ecfex.dll"),
                        root.resolve("usr/lib/libvulkan_wrapper.so"),root.resolve("usr/share/vulkan/icd.d/wrapper_icd.aarch64.json")}){
                    flip(file);
                    ComponentRepair repair=ComponentRepair.inspect(image,env);
                    String report=repair.report();
                    check(repair.available() && report.lines().count()==1 && report.contains(file.getFileName()+" — SHA-256 mismatch"),report);
                    check(repair.includesSharedGraphics()==file.startsWith(root.resolve("usr")),"scope of shared warning");
                    reject(repair,(asset,stage,items)->{
                        Files.copy(file,items.values().iterator().next().toPath());
                        return true;
                    },"SHA-256 mismatch");
                    check(repair.restore(extract)==1,"single-file restore");
                }
                System.out.println("Verified all eight real components, late changes, same-size corruption and selective restore");
            }
            try(var files=Files.list(dir)){check(files.count()==1,"staging files left behind");}
            check("untouched".equals(Files.readString(other.resolve("wfm.exe"))),"changed active alias");
            check("kept".equals(Files.readString(save)),"save changed");
            System.out.println("Bundled component reports, linked folders, incomplete archives and stale repairs passed");
        }finally{
            try(var paths=Files.walk(dir)){
                for(Path p:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(p);
            }
        }
    }
}
