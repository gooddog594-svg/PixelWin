package com.winlator.cmod.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

/** One game folder per ZIP. Never import over the top of another save. */
public final class SaveBackup {
    private SaveBackup() {}
    private static final String HEADER="PixelWin-save-v1.txt";
    private static final String USER="users/xuser/";
    private static final String SAVED="Saved Games", MY="Documents/My Games";
    private static final int MAX_FILES=4096, MAX_DEPTH=16;
    private static final long MAX_BYTES=256L<<20;
    public static final long ARCHIVE_LIMIT=MAX_BYTES+(8L<<20);
    private static final LinkOption NO_LINKS=LinkOption.NOFOLLOW_LINKS;

    public static final class Summary {
        public final String folder;
        public final int files;
        public final long bytes;
        private final byte[] digest;
        private Summary(String folder,int files,long bytes,byte[] digest) {
            this.folder=folder;
            this.files=files;
            this.bytes=bytes;
            this.digest=digest;
        }
        public String details(){
            return folder+"\n"+files+(files==1?" file":" files")+" · "+bytes+" bytes";
        }
        public boolean matches(InputStream source) throws IOException {
            if(source==null)return false;
            MessageDigest hash=sha256();
            byte[] buffer=new byte[65536];
            long remaining=ARCHIVE_LIMIT;
            for(int n;(n=source.read(buffer))!=-1;){
                remaining-=n;
                if(remaining<0)return false;
                hash.update(buffer,0,n);
            }
            return MessageDigest.isEqual(digest,hash.digest());
        }
        public boolean sameArchive(Summary other){
            return other!=null && MessageDigest.isEqual(digest,other.digest);
        }
    }

    private static void part(String value) throws IOException {
        if(value.isEmpty() || value.length()>180 || value.endsWith(".") || !value.equals(value.trim())
                || value.getBytes(StandardCharsets.UTF_8).length>255
                || value.matches("(?i)(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:[.].*)?")
                || value.matches("(?s).*[\\p{Cntrl}\\u202A-\\u202E\\u2066-\\u2069\\\\/:*?\"<>|].*"))
            throw new IOException("Unsupported file or folder name in save.");
    }

    // A name that differs only in case can still be the same folder for Wine.
    private static Path child(Path parent,String name) throws IOException {
        part(name);
        Path candidate=null;
        if(Files.isDirectory(parent,NO_LINKS)){
            try(DirectoryStream<Path> names=Files.newDirectoryStream(parent)){
                for(Path p:names)if(name.equalsIgnoreCase(p.getFileName().toString())){
                    if(candidate!=null)throw new IOException("Ambiguous folder names. Check "+name+".");
                    candidate=p;
                }
            }
        }
        if(candidate==null)candidate=parent.resolve(name);
        if(Files.isSymbolicLink(candidate))throw new IOException("Linked save folders are not supported.");
        return candidate;
    }

    private static Path under(Path root,String path) throws IOException {
        if(!Files.isDirectory(root,NO_LINKS))throw new IOException("Game storage is unavailable.");
        for(String name:path.split("/",-1))root=child(root,name);
        return root;
    }

    private static Path steamRoot(File drive) throws IOException {
        File exe=SteamLibrary.client(drive);
        if(exe==null || !SteamLibrary.savedIssue(drive).isEmpty())
            throw new IOException("Choose the Steam installation first.");
        return exe.getParentFile().toPath();
    }

    private static boolean windowsFolder(String key) throws IOException {
        if(key==null || key.length()>400)throw new IOException("Invalid save label.");
        String[] parts=key.split("/",-1);
        if((key.startsWith(SAVED+"/") && parts.length==2) || (key.startsWith(MY+"/") && parts.length==3))
        {
            part(parts[parts.length-1]);
            return true;
        }
        if(parts.length==4 && "Steam".equals(parts[0]) && SteamLibrary.valid(parts[1])
                && SteamLibrary.valid(parts[2]) && "remote".equals(parts[3])){
            return false;
        }
        throw new IOException("Unsupported save location.");
    }

    private static Path destination(File drive,String key) throws IOException {
        if(windowsFolder(key))return under(drive.toPath(),USER+key);
        String[] parts=key.split("/");
        Path account=under(steamRoot(drive),"userdata/"+parts[1]);
        if(!Files.isDirectory(account,NO_LINKS))throw new IOException("Open Steam with the matching account first.");
        return under(account,parts[2]+"/remote");
    }

    private static List<String> directories(Path path,boolean numeric) throws IOException {
        List<String> names=new ArrayList<>();
        if(!Files.isDirectory(path,NO_LINKS))return names;
        try(DirectoryStream<Path> items=Files.newDirectoryStream(path)){
            int count=0;
            for(Path entry:items){
                if(++count>4096)throw new IOException("Too many entries in the save location.");
                String name=entry.getFileName().toString();
                if(name.startsWith(".") || (numeric && !SteamLibrary.valid(name)))continue;
                if(!Files.isDirectory(entry,NO_LINKS))continue;
                try{part(name);}catch(IOException invalid){continue;}
                names.add(name);
            }
        }
        return names;
    }

    public static List<String> folders(File drive) throws IOException {
        List<String> found=new ArrayList<>();
        for(String base:new String[]{SAVED,MY}){
            Path parent;
            try{parent=under(drive.toPath(),USER+base);}catch(IOException unavailable){continue;}
            for(String name:directories(parent,false))found.add(base+"/"+name);
        }
        Path users=null;
        try{users=under(steamRoot(drive),"userdata");}catch(IOException unavailable){/* Windows saves still work. */}
        if(users!=null)for(String account:directories(users,true)){
            Path user=users.resolve(account);
            for(String id:directories(user,true)){
                Path remote;
                try{remote=child(user.resolve(id),"remote");}catch(IOException linked){continue;}
                if(Files.isDirectory(remote,NO_LINKS))found.add("Steam/"+account+"/"+id+"/remote");
            }
        }
        found.sort(String.CASE_INSENSITIVE_ORDER);
        return found;
    }

    // Wine resolves path components without regard to case. Check the whole tree
    // while reviewing a ZIP so an entry can't double as a file and a directory.
    private static final class PathNode {
        final String spelling;
        final Map<String,PathNode> children;

        PathNode(String spelling,boolean directory){
            this.spelling=spelling;
            children=directory?new TreeMap<>(String.CASE_INSENSITIVE_ORDER):null;
        }

        void add(String name) throws IOException {
            if(name.length()>512)throw new IOException("Save path is too long.");
            String[] fields=name.split("/",-1);
            if(fields.length>MAX_DEPTH)throw new IOException("Save folders are too deep.");
            PathNode current=this;
            for(int i=0;i<fields.length;i++){
                String field=fields[i];
                part(field);
                boolean directory=i+1<fields.length;
                PathNode node=current.children.get(field);
                if(node==null){
                    node=new PathNode(field,directory);
                    current.children.put(field,node);
                } else if(!directory || node.children==null || !field.equals(node.spelling)){
                    throw new IOException("Conflicting file or folder names in save.");
                }
                current=node;
            }
        }
    }

    private static final class Limits {
        int files;
        long bytes;
        final PathNode root=new PathNode("",true);
        final byte[] buffer=new byte[65536];
        void add(String name,long length) throws IOException {
            root.add(name);
            if(++files>MAX_FILES || length<0 || length>MAX_BYTES-bytes)
                throw new IOException("Choose a smaller save folder (up to 4,096 files and 256 MiB).");
            bytes+=length;
        }
    }

    // Check source lengths during streaming, including files that grow after inspection.
    private static long transfer(InputStream in,OutputStream out,byte[] buffer,long length) throws IOException {
        CRC32 crc=new CRC32();
        long remaining=length;
        for(int n;(n=in.read(buffer))!=-1;){
            remaining-=n;
            if(remaining<0)throw new IOException("Save size changed. Retry with the game closed.");
            if(out!=null)out.write(buffer,0,n);
            crc.update(buffer,0,n);
        }
        if(remaining!=0)throw new IOException("Incomplete save file.");
        return crc.getValue();
    }

    public static Summary create(File drive,String key,File temporary) throws IOException {
        Path folder=destination(drive,key);
        if(!Files.isDirectory(folder,NO_LINKS))throw new IOException("Save folder unavailable. Scan again.");
        Limits limits=new Limits();
        try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(temporary)))){
            zip.putNextEntry(new ZipEntry(HEADER));
            zip.write(key.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            Files.walkFileTree(folder,EnumSet.noneOf(FileVisitOption.class),MAX_DEPTH,new SimpleFileVisitor<Path>(){
                @Override public FileVisitResult visitFile(Path path,BasicFileAttributes attrs)throws IOException{
                    if(!attrs.isRegularFile())throw new IOException("Save includes a link, special file or overly deep folder.");
                    String name=folder.relativize(path).toString();
                    limits.add(name,attrs.size());
                    ZipEntry entry=new ZipEntry("data/"+name);
                    entry.setTime(attrs.lastModifiedTime().toMillis());
                    zip.putNextEntry(entry);
                    try(InputStream in=Files.newInputStream(path,NO_LINKS)){
                        transfer(in,zip,limits.buffer,attrs.size());
                    }
                    zip.closeEntry();
                    if(!attrs.lastModifiedTime().equals(Files.getLastModifiedTime(path,NO_LINKS)))
                        throw new IOException("A save changed during backup. Close the game and retry.");
                    return FileVisitResult.CONTINUE;
                }
            });
            if(limits.files==0)throw new IOException("No files in this save folder.");
        }
        return inspect(temporary);
    }

    // Use a private cache file and re-read the chosen Android document after writing it.
    public static void copy(InputStream source,OutputStream target) throws IOException {
        if(source==null || target==null)throw new IOException("Could not open the backup document.");
        byte[] buffer=new byte[65536];
        long remaining=ARCHIVE_LIMIT;
        for(int n;(n=source.read(buffer))!=-1;){
            remaining-=n;
            if(remaining<0)throw new IOException("Backup archive is too large.");
            target.write(buffer,0,n);
        }
    }

    private static MessageDigest sha256(){
        try{return MessageDigest.getInstance("SHA-256");}
        catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }

    private static byte[] digest(File file) throws IOException {
        if(!Files.isRegularFile(file.toPath(),NO_LINKS) || file.length()>ARCHIVE_LIMIT)
            throw new IOException("Invalid or oversized backup.");
        MessageDigest hash=sha256();
        try(InputStream in=Files.newInputStream(file.toPath(),NO_LINKS)){
            byte[] buffer=new byte[65536];
            for(int n;(n=in.read(buffer))!=-1;)hash.update(buffer,0,n);
        }
        return hash.digest();
    }

    private static String folder(ZipFile zip) throws IOException {
        ZipEntry header=zip.getEntry(HEADER);
        if(header==null || header.getSize()<1 || header.getSize()>1024 || zip.size()<2 || zip.size()>MAX_FILES+1)
            throw new IOException("Choose a PixelWin save backup ZIP.");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(InputStream in=zip.getInputStream(header)){
            if(transfer(in,out,new byte[1024],header.getSize())!=header.getCrc())
                throw new IOException("Damaged backup label.");
        }
        String key=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(out.toByteArray())).toString();
        windowsFolder(key); // Validate the complete label before displaying it.
        return key;
    }

    private static Limits read(ZipFile zip,Path staging) throws IOException {
        Limits limits=new Limits();
        Enumeration<? extends ZipEntry> entries=zip.entries();
        while(entries.hasMoreElements()){
            ZipEntry entry=entries.nextElement();
            if(entry.getName().equals(HEADER))continue;
            if(!entry.getName().startsWith("data/") || entry.isDirectory())
                throw new IOException("Unexpected item in save backup.");
            String name=entry.getName().substring(5);
            limits.add(name,entry.getSize());
            Path file=staging==null ? null : staging.resolve(name);
            if(file!=null)Files.createDirectories(file.getParent());
            try(InputStream in=zip.getInputStream(entry);
                OutputStream out=file==null ? null : Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)){
                if(transfer(in,out,limits.buffer,entry.getSize())!=entry.getCrc())
                    throw new IOException("Damaged file in save backup.");
            }
            if(file!=null && entry.getTime()>0)
                Files.setLastModifiedTime(file,java.nio.file.attribute.FileTime.fromMillis(entry.getTime()));
        }
        if(limits.files==0 || limits.files+1!=zip.size())throw new IOException("Incomplete backup.");
        return limits;
    }

    public static Summary inspect(File archive) throws IOException {
        byte[] hash=digest(archive);
        try(ZipFile zip=new ZipFile(archive)){
            String key=folder(zip);
            Limits limits=read(zip,null);
            return new Summary(key,limits.files,limits.bytes,hash);
        }
    }

    public static void checkDestination(File drive,Summary summary) throws IOException {
        Path target=destination(drive,summary.folder);
        if(!Files.notExists(target,NO_LINKS))
            throw new IOException("The target save folder already exists or cannot be checked. No saves were replaced.");
    }

    public static void restore(File drive,File archive,Summary reviewed) throws IOException {
        if(!MessageDigest.isEqual(reviewed.digest,digest(archive)))
            throw new IOException("The archive changed after review. Choose the backup again.");
        checkDestination(drive,reviewed);
        Path target=destination(drive,reviewed.folder);
        Files.createDirectories(target.getParent());
        Path stage=Files.createTempDirectory(target.getParent(),".pixelwin-save-");
        try {
            try(ZipFile zip=new ZipFile(archive)){
                if(!reviewed.folder.equals(folder(zip)))throw new IOException("Save folder changed.");
                Limits result=read(zip,stage);
                if(result.files!=reviewed.files || result.bytes!=reviewed.bytes)
                    throw new IOException("Save files changed.");
            }
            checkDestination(drive,reviewed);
            if(!target.equals(destination(drive,reviewed.folder)))throw new IOException("Save location changed.");
            Files.move(stage,target);
        } finally {
            if(Files.exists(stage,NO_LINKS))Files.walkFileTree(stage,new SimpleFileVisitor<Path>(){
                @Override public FileVisitResult visitFile(Path path,BasicFileAttributes attrs)throws IOException{
                    Files.delete(path);
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult postVisitDirectory(Path path,IOException error)throws IOException{
                    if(error!=null)throw error;
                    Files.delete(path);
                    return FileVisitResult.CONTINUE;
                }
            });
        }
    }
}
