package com.winlator.cmod.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A review of the stock components in one environment. No paths from user input. */
public final class ComponentRepair {
    private final File image, environment;
    private final Map<RuntimeFiles.Output,File> targets=new LinkedHashMap<>();
    private final List<String> details=new ArrayList<>();
    private final List<String> identities=new ArrayList<>();
    private boolean blocked, shared;

    private ComponentRepair(File image,File environment){
        this.image=image;
        this.environment=environment;
    }

    public String report(){return String.join("\n",details);}
    public boolean available(){return !blocked && !targets.isEmpty();}
    public boolean includesSharedGraphics(){return shared;}
    public boolean matches(File currentImage,File currentHome){
        return image.equals(currentImage) && environment.equals(currentHome);
    }

    public static ComponentRepair inspect(File image,File environment){
        ComponentRepair plan=new ComponentRepair(image,environment);
        for(RuntimeFiles.Component component:RuntimeFiles.Component.values()){
            for(RuntimeFiles.Output output:component.outputs){
                File file=component.target(image,environment,output);
                File root=component==RuntimeFiles.Component.WRAPPER?image:environment;
                String problem=plan.check(root,file,output);
                if(problem==null)continue;
                plan.details.add(component.label+" · "+output.member+" — "+problem);
                plan.targets.put(output,file);
                if(component==RuntimeFiles.Component.WRAPPER)plan.shared=true;
            }
        }
        return plan;
    }

    private String check(File root,File file,RuntimeFiles.Output output){
        try {
            Path parent=root.toPath();
            // Never follow the active /home/xuser alias or a substituted parent.
            for(Path item:parent.relativize(file.getParentFile().toPath())){
                if(!checkDirectory(parent))return "missing or linked folder";
                parent=parent.resolve(item);
            }
            if(!checkDirectory(parent))return "missing or linked folder";
            Path path=file.toPath();
            if(Files.notExists(path,LinkOption.NOFOLLOW_LINKS)){
                identities.add("missing");
                return "missing";
            }
            BasicFileAttributes info=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
            if(!info.isRegularFile()){
                blocked=true;
                return info.isSymbolicLink()?"linked file":"not a file";
            }
            identities.add(info.fileKey()+"/"+info.lastModifiedTime()+"/"+info.size());
            String issue=output.issue(file);
            if("unreadable".equals(issue) || "could not verify".equals(issue))blocked=true;
            return issue;
        }catch(IOException | SecurityException unavailable){
            blocked=true;
            return "could not verify";
        }
    }

    private boolean checkDirectory(Path path)throws IOException{
        if(Files.notExists(path,LinkOption.NOFOLLOW_LINKS)){
            blocked=true;
            return false;
        }
        BasicFileAttributes info=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
        if(!info.isDirectory()){
            blocked=true;
            return false;
        }
        identities.add(String.valueOf(info.fileKey()));
        return true;
    }

    private void recheck()throws IOException{
        ComponentRepair current=inspect(image,environment);
        if(!current.available() || !details.equals(current.details) || !identities.equals(current.identities))
            throw new IOException("Windows files changed after review. Check startup files again.");
    }

    // Caller verifies the archive and checks the selected environment and preset.
    public int restore(RuntimeRepair.Extractor extractor)throws IOException{
        if(!available())throw new IOException("Component repair is unavailable. Check the listed files and folders.");
        recheck();
        Path stage=Files.createTempDirectory(image.getParentFile().toPath(),"pw-components-");
        Map<RuntimeFiles.Output,File> staged=new LinkedHashMap<>();
        try {
            for(RuntimeFiles.Component component:RuntimeFiles.Component.values()){
                Map<String,File> entries=new LinkedHashMap<>();
                for(RuntimeFiles.Output output:component.outputs){
                    if(!targets.containsKey(output))continue;
                    File copy=stage.resolve(Integer.toString(staged.size())).toFile();
                    staged.put(output,copy);
                    entries.put(output.member,copy);
                }
                if(!entries.isEmpty() && !extractor.extract(component.asset,stage.toFile(),entries))
                    throw new IOException("Could not read "+component.asset+". Check free space and retry.");
            }
            for(Map.Entry<RuntimeFiles.Output,File> item:staged.entrySet()){
                String problem=item.getKey().issue(item.getValue());
                if(problem!=null)throw new IOException("Cannot restore "+item.getKey().member+" — "+problem);
            }
            recheck();
            for(Map.Entry<RuntimeFiles.Output,File> item:staged.entrySet()){
                Path target=targets.get(item.getKey()).toPath();
                Files.move(item.getValue().toPath(),target,StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            }
            String remaining=inspect(image,environment).report();
            if(!remaining.isEmpty())throw new IOException("Check the remaining files\n"+remaining);
            return staged.size();
        }finally{
            for(File copy:staged.values())Files.deleteIfExists(copy.toPath());
            Files.deleteIfExists(stage);
        }
    }
}
