package com.winlator.cmod.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public final class WineLog implements Closeable {
    private final File current;
    private FileOutputStream output;
    private int size;

    public static File file(File root, int id) {
        return new File(root, id > 0 ? "wine-debug-" + id + ".txt" : "last-wine-debug.txt");
    }

    private static File previous(File current) {
        return new File(current.getPath() + ".previous");
    }

    public WineLog(File file) throws IOException {
        current = file;
        Files.deleteIfExists(previous(file).toPath());
        output = new FileOutputStream(file);
    }

    public void append(String line) throws IOException {
        byte[] bytes = (line.substring(0, Math.min(4096, line.length())) + "\n").getBytes(StandardCharsets.UTF_8);
        if (size + bytes.length > 131072) {
            output.close();
            Files.move(current.toPath(), previous(current).toPath(), StandardCopyOption.REPLACE_EXISTING);
            output = new FileOutputStream(current);
            size = 0;
        }
        output.write(bytes);
        size += bytes.length;
    }

    public static String tail(File file) throws IOException {
        byte[] data = new byte[65536];
        int start = data.length;
        for (File part : new File[]{file, previous(file)}) {
            if (start == 0 || !part.isFile()) continue;
            try (RandomAccessFile in = new RandomAccessFile(part, "r")) {
                int count = (int)Math.min(start, in.length());
                in.seek(in.length() - count);
                start -= count;
                in.readFully(data, start, count);
            }
        }
        while (start < data.length && (data[start] & 0xc0) == 0x80) start++;
        return new String(data, start, data.length - start, StandardCharsets.UTF_8);
    }

    public void close() throws IOException { output.close(); }
}
