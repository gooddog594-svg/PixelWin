package com.winlator.cmod.core;

import java.io.*;
import java.nio.channels.FileChannel;

public final class RuntimeCopy {
    private RuntimeCopy() {}

    public static void install(File source, File destination) throws IOException {
        File parent = destination.getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs()))
            throw new IOException("Missing runtime directory");
        try (FileInputStream input = new FileInputStream(source)) {
            long length = input.getChannel().size();
            if (length == 0) throw new IOException("Empty runtime library");
            File temp = File.createTempFile("runtime-", ".part", parent);
            try {
                try (FileOutputStream output = new FileOutputStream(temp)) {
                    FileChannel channel = input.getChannel();
                    long copied = 0;
                    while (copied < length) {
                        long bytes = channel.transferTo(copied, length - copied, output.getChannel());
                        if (bytes == 0) {
                            channel.position(copied);
                            byte[] buffer = new byte[65536];
                            for (int n; (n = input.read(buffer)) != -1;) output.write(buffer, 0, n);
                            break;
                        }
                        copied += bytes;
                    }
                }
                if (temp.length() != length || !temp.renameTo(destination))
                    throw new IOException("Incomplete runtime library " + destination.getName());
            } finally {
                temp.delete();
            }
        }
    }
}
