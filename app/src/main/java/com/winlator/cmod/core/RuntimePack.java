package com.winlator.cmod.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

public final class RuntimePack {
    public static final long FULL=699660031L;
    private static final long PAYLOAD=620798540L;
    // Sorted UTF-8 path, NUL and binary SHA-256 of each upstream runtime asset.
    private static final String CONTENT="7d99dbfaa5d07b8269a47e2a9b1a603d86bce7d02b904c06fda950d51bfbc758";
    private static boolean asset(String name){
        return name.startsWith("assets/") && (name.endsWith(".txz") || name.endsWith(".tzst"));
    }
    public static boolean compactSize(File file){
        return file.length()>PAYLOAD && file.length()<PAYLOAD+65536;
    }
    public static boolean installed(File file) {
        if(file.length()==FULL)return true;
        if(!compactSize(file))return false;
        try(ZipFile zip=new ZipFile(file)){
            return zip.size()==57 && zip.getEntry("assets/imagefs.txz")!=null;
        }catch(IOException e){return false;}
    }
    public static boolean verify(File file,String originalHash)throws Exception {
        if(!compactSize(file))return Transfer.matches(file,FULL,originalHash);
        try(ZipFile zip=new ZipFile(file)){
            if(zip.size()!=57)return false;
            TreeSet<String> names=new TreeSet<>();
            Enumeration<? extends ZipEntry> entries=zip.entries();
            while(entries.hasMoreElements()){
                ZipEntry item=entries.nextElement();
                if(!asset(item.getName()) || item.getMethod()!=ZipEntry.STORED || !names.add(item.getName()))return false;
            }
            MessageDigest all=MessageDigest.getInstance("SHA-256");
            MessageDigest part=MessageDigest.getInstance("SHA-256");
            byte[] buffer=new byte[131072];
            for(String name:names){
                all.update(name.getBytes(StandardCharsets.UTF_8));
                all.update((byte)0);
                try(InputStream in=zip.getInputStream(zip.getEntry(name))){
                    for(int n;(n=in.read(buffer))!=-1;)part.update(buffer,0,n);
                }
                all.update(part.digest());
            }
            StringBuilder hex=new StringBuilder();
            for(byte b:all.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));
            return CONTENT.equals(hex.toString());
        }catch(IOException corrupt){return false;}
    }

    public static synchronized long compact(File file,String originalHash)throws Exception {
        File temp=new File(file.getPath()+".packing");
        if(temp.exists() && !temp.delete())throw new IOException("Cannot clear unfinished cleanup");
        if(file.getParentFile().getUsableSpace()<640000000L)throw new IOException("Cleanup needs 640 MB of temporary free space.");
        if(!Transfer.matches(file,FULL,originalHash))throw new IOException("Verify and repair the runtime first.");
        try{
            try(ZipFile src=new ZipFile(file);
                FileOutputStream raw=new FileOutputStream(temp);
                ZipOutputStream out=new ZipOutputStream(new BufferedOutputStream(raw,131072))){
                byte[] buffer=new byte[131072];
                Enumeration<? extends ZipEntry> entries=src.entries();
                while(entries.hasMoreElements()){
                    ZipEntry item=entries.nextElement();
                    if(!asset(item.getName()))continue;
                    ZipEntry copy=new ZipEntry(item.getName());
                    copy.setMethod(ZipEntry.STORED);
                    copy.setSize(item.getSize());
                    copy.setCompressedSize(item.getSize());
                    copy.setCrc(item.getCrc());
                    out.putNextEntry(copy);
                    try(InputStream in=src.getInputStream(item)){
                        for(int n;(n=in.read(buffer))!=-1;)out.write(buffer,0,n);
                    }
                    out.closeEntry();
                }
                out.finish();
                out.flush();
                raw.getFD().sync();
            }
            if(!compactSize(temp)||!verify(temp,originalHash))throw new IOException("Runtime package verification failed.");
            if(!temp.renameTo(file))throw new IOException("Could not replace runtime archive.");
            return FULL-file.length();
        }finally{temp.delete();}
    }
}
