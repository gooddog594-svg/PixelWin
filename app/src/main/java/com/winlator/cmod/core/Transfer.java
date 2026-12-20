package com.winlator.cmod.core;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.function.LongConsumer;

public final class Transfer {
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
    public static void fetch(String url, File to, long limit, String sha, LongConsumer progress) throws Exception {
        HttpURLConnection conn = (HttpURLConnection)new URL(url).openConnection();
        conn.setConnectTimeout(25000);
        conn.setReadTimeout(60000);
        conn.setRequestProperty("Accept-Encoding", "identity");
        try {
            if (conn.getResponseCode()!=200 || !conn.getURL().getProtocol().equals("https"))
                throw new IOException("Download failed (HTTP " + conn.getResponseCode()+")");
            try(InputStream in=conn.getInputStream()){copy(in,to,limit,sha,progress);}
        } finally {conn.disconnect();}
    }
    public static void copy(InputStream in, File to, long limit, String sha, LongConsumer progress) throws Exception {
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
            if(!tmp.renameTo(to)) throw new IOException("Cannot install file");
        } finally {tmp.delete();}
    }
}
