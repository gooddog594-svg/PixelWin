package com.winlator.cmod.core;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.function.LongConsumer;
import java.util.function.BooleanSupplier;

public final class Transfer {
    public static final long STEAM_BYTES=2380800L;
    public static final String STEAM_HASH="7d3654531c32d941b8cae81c4137fc542172bfa9635f169cb392f245a0a12bcb";

    public static File steamCache(File dir) {
        return new File(dir,"steam-"+STEAM_HASH.substring(0,8)+".exe");
    }

    // Metadata only on the UI thread. Never use this to authorise a launch.
    public static String steamProgress(File dir) {
        File cache=steamCache(dir);
        File partial=new File(cache.getPath()+".partial");
        try {
            if(java.nio.file.Files.isSymbolicLink(partial.toPath()) || !partial.isFile()
                    || !partial.canRead())return "";
            long bytes=partial.length();
            if(bytes<=0 || bytes>STEAM_BYTES)return "";
            if(bytes==STEAM_BYTES)return "SteamSetup.exe · download saved, verification pending";
            return "SteamSetup.exe · "+(bytes*100/STEAM_BYTES)+"% saved ("+bytes+" of "+STEAM_BYTES+" bytes)";
        } catch(SecurityException unavailable) {
            return "";
        }
    }

    // Called on a worker. A cached installer is shared by all environments.
    public static String steamCacheReport(File dir) {
        File cache=steamCache(dir);
        try {
            if(java.nio.file.Files.isSymbolicLink(cache.toPath()))
                return "Shared Steam installer cache is linked. Use a saved SteamSetup.exe.";
            if(cache.isFile() && matches(cache,STEAM_BYTES,STEAM_HASH))
                return "Verified installer cached. Steam setup can restore C:\\SteamSetup.exe without downloading it again.";
            String progress=steamProgress(dir);
            if(!progress.isEmpty())return progress;
            if(cache.exists())return "Cached Steam installer failed file checks. Retry the download or use a saved SteamSetup.exe.";
            return "No cached installer. Use the Valve download or a saved SteamSetup.exe if needed.";
        } catch(Exception unavailable) {
            return "Cannot check the Steam installer cache.";
        }
    }

    // The installer in C: and the shared cache may be in different states.
    public static String setupReport(File drive,File cacheDir) {
        File staged=new File(drive,"SteamSetup.exe");
        String issue=steamInstallerIssue(staged);
        String title="Steam setup · only needed to install or repair\n";
        if(issue.isEmpty())return title+"C:\\SteamSetup.exe verified. Setup can reuse this copy.";
        if(java.nio.file.Files.isSymbolicLink(staged.toPath()) || (staged.exists() && !staged.isFile()))
            return title+issue+"\nCheck the existing item before running setup.";
        return title+issue+"\n"+steamCacheReport(cacheDir);
    }

    /** Check the staged copy again on the launch worker. The guest can change C: files. */
    public static String steamInstallerIssue(File file) {
        String name="C:\\SteamSetup.exe";
        try {
            if(java.nio.file.Files.isSymbolicLink(file.toPath())) return name+" is a symbolic link.";
            if(!file.exists()) return name+" is missing.";
            if(!file.isFile()) return name+" is not a regular file. Back up the existing item before retrying.";
            if(!file.canRead()) return name+" is unreadable.";
            if(file.length()!=STEAM_BYTES) return name+" has the wrong size ("+file.length()+" bytes).";
            return matches(file,STEAM_BYTES,STEAM_HASH) ? "" : name+" failed SHA-256 verification.";
        } catch(Exception unavailable) {
            return "Could not verify "+name+".";
        }
    }

    public static boolean matches(File src,long size,String expected) throws Exception {
        if(!src.isFile() || src.length()!=size)return false;
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(src)){
            byte[] buffer=new byte[131072];
            for(int n;(n=in.read(buffer))!=-1;)digest.update(buffer,0,n);
        }
        StringBuilder hex=new StringBuilder();
        for(byte b:digest.digest())hex.append(String.format("%02x",b&255));
        return expected.equals(hex.toString());
    }
    // Only for immutable archives with a pinned size and digest.
    public static synchronized void resume(URL url, File target, long size, String sha,
                                           LongConsumer progress) throws Exception {
        File partial=new File(target.getPath()+".partial");
        if(java.nio.file.Files.isSymbolicLink(partial.toPath()) || (partial.exists() && !partial.isFile()))
            throw new IOException("The partial download is not a regular file. Choose a verified local copy instead.");
        if(partial.length()>size && !partial.delete())throw new IOException("Cannot reset download");
        long offset=partial.length();
        while(offset<size){
            HttpURLConnection conn=(HttpURLConnection)url.openConnection();
            try {
                conn.setConnectTimeout(25000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("Accept-Encoding","identity");
                if(offset>0)conn.setRequestProperty("Range","bytes="+offset+"-");
                int code=conn.getResponseCode();
                if(!"https".equals(conn.getURL().getProtocol()))throw new IOException("HTTPS required");
                String expected="bytes "+offset+"-"+(size-1)+"/"+size;
                // A stale range can otherwise trap every retry at the same offset.
                // Keep the partial until a fresh response is accepted. Only retry once.
                if(code==416 && offset>0){
                    offset=0;
                    continue;
                }
                if(code==200)offset=0;
                else if(code!=206 || !expected.equals(conn.getHeaderField("Content-Range")))
                    throw new IOException("Unexpected download response (HTTP "+code+"). Retry setup.");
                long announced=conn.getContentLengthLong();
                if(announced>=0 && announced!=size-offset)
                    throw new IOException("Unexpected download size. Expected "+(size-offset)
                        +" bytes, received a response for "+announced+". Saved files are unchanged.");
                long next=offset;
                progress.accept(offset);
                try(InputStream in=conn.getInputStream();
                    FileOutputStream out=new FileOutputStream(partial,offset>0)){
                    byte[] buf=new byte[131072];
                    for(int n;(n=in.read(buf))!=-1;){
                        if(n>size-offset)throw new IOException("Unexpected download size");
                        out.write(buf,0,n);
                        offset+=n;
                        if(offset>=next){progress.accept(offset);next=offset+1048576;}
                    }
                    out.getFD().sync();
                }
                if(offset<size)throw new EOFException("Download interrupted at "+(offset*100/size)+"%. Retry to resume.");
            } finally {conn.disconnect();}
        }
        progress.accept(size);
        if(!matches(partial,size,sha)){
            partial.delete();
            throw new IOException("Download checksum failed. Retry to download a fresh copy.");
        }
        if(!partial.renameTo(target))throw new IOException("Cannot install verified file");
    }
    private static void checkDestination(BooleanSupplier current) throws IOException {
        if(!current.getAsBoolean())
            throw new IOException("The Windows drive changed or is unavailable. Reopen the selected environment and retry.");
    }

    public static void installer(URL url, File cache, File target, long size,
                                 String sha, LongConsumer progress) throws Exception {
        installer(url,cache,target,size,sha,progress,()->true);
    }

    // The verified cache survives an environment switch. Never redirect a pending installation.
    public static synchronized void installer(URL url, File cache, File target, long size,
                                              String sha, LongConsumer progress, BooleanSupplier current) throws Exception {
        checkDestination(current);
        if (java.nio.file.Files.isSymbolicLink(target.toPath()) || (target.exists() && !target.isFile()))
            throw new IOException("C:\\SteamSetup.exe is not a regular file. The existing item was left in place.");
        if (matches(target,size,sha)) {
            checkDestination(current);
            progress.accept(size);
            return;
        }
        if (java.nio.file.Files.isSymbolicLink(cache.toPath()) || (cache.exists() && !cache.isFile()))
            throw new IOException("The Steam installer cache is not a regular file. Use a saved SteamSetup.exe.");
        if (!matches(cache,size,sha)) resume(url,cache,size,sha,progress);
        try (InputStream in = new FileInputStream(cache)) {
            copy(in,target,size,sha,ignored -> {},current);
        }
        progress.accept(size);
    }
    public static void copy(InputStream in, File to, long limit, String sha, LongConsumer progress) throws Exception {
        copy(in,to,limit,sha,progress,()->true);
    }

    public static void copy(InputStream in, File to, long limit, String sha,
                            LongConsumer progress, BooleanSupplier current) throws Exception {
        checkDestination(current);
        File tmp=File.createTempFile("pw-", ".part",to.getParentFile());
        try {
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            byte[] buf=new byte[131072];
            long count=0, next=0;
            try(FileOutputStream out=new FileOutputStream(tmp)){
                for(int n;(n=in.read(buf))!=-1;){
                    count+=n;
                    if(count>limit)throw new IOException("File too large");
                    out.write(buf,0,n);
                    md.update(buf,0,n);
                    if(count>=next){progress.accept(count);next=count+1048576;}
                }
                out.getFD().sync();
            }
            StringBuilder hash=new StringBuilder();
            for(byte b:md.digest())hash.append(String.format("%02x",b&255));
            if(sha!=null && !hash.toString().equals(sha))throw new IOException("Checksum mismatch. This version may have changed.");
            if(sha==null)try(RandomAccessFile pe=new RandomAccessFile(tmp,"r")){
                if(pe.readUnsignedShort()!=0x4d5a)throw new IOException("Expected a Windows EXE");
                pe.seek(60);
                long offset=Integer.toUnsignedLong(Integer.reverseBytes(pe.readInt()));
                pe.seek(offset);
                if(pe.readInt()!=0x50450000)throw new IOException("Missing PE header");
                int machine=Short.toUnsignedInt(Short.reverseBytes(pe.readShort()));
                if(machine!=0x14c && machine!=0x8664 && machine!=0xaa64)throw new IOException("Unsupported CPU");
            }
            checkDestination(current);
            if(java.nio.file.Files.isSymbolicLink(to.toPath()) || (to.exists() && !to.isFile()))
                throw new IOException("The destination is a link or special file. The existing item was left in place.");
            if(!tmp.renameTo(to)) throw new IOException("Cannot install file");
        } finally {tmp.delete();}
    }
}
