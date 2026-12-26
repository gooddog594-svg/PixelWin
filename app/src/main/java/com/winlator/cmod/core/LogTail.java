package com.winlator.cmod.core;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

/**
 * Bounded log file that keeps the most recent lines.
 *
 * Wine diagnostics can produce far more output than the bound before the
 * failure that matters, so keeping only the head loses the actual error.
 * Lines are appended to the file as they arrive; once the bound is passed
 * the oldest half is dropped and the file is rewritten, which keeps the
 * rewrite cost amortised instead of paying it for every line.
 */
public final class LogTail {
    static final String OMITTED = "[earlier log lines omitted]\n";
    private static final int MAX_LINE_CHARS = 4096;

    private final File file;
    private final int maxChars;
    private final StringBuilder tail = new StringBuilder();
    private BufferedWriter writer;
    private boolean omitted;

    public LogTail(File file, int maxChars) throws IOException {
        if (maxChars < MAX_LINE_CHARS) throw new IllegalArgumentException("Log bound too small");
        this.file = file;
        this.maxChars = maxChars;
        this.writer = new BufferedWriter(new FileWriter(file));
    }

    // Bound memory even when an older build left a very large log.
    public static String readRecent(File file, int maxChars) throws IOException {
        if (maxChars < MAX_LINE_CHARS || maxChars > 1048576)
            throw new IllegalArgumentException("Invalid log limit");
        try (java.io.RandomAccessFile in = new java.io.RandomAccessFile(file, "r")) {
            long length = in.length();
            int count = (int)Math.min(length, 4L * maxChars);
            in.seek(length - count);
            byte[] data = new byte[count];
            in.readFully(data);
            String text = new String(data, java.nio.charset.StandardCharsets.UTF_8);
            if (length == count && text.length() <= maxChars) return text;
            int start = Math.max(0, text.length() - maxChars + OMITTED.length());
            if (start < text.length() && Character.isLowSurrogate(text.charAt(start))) start++;
            return OMITTED + text.substring(start);
        }
    }

    public synchronized void append(String line) throws IOException {
        if (writer == null) return;
        String bounded = line.length() > MAX_LINE_CHARS ? line.substring(0, MAX_LINE_CHARS) : line;
        String entry = bounded + "\n";
        tail.append(entry);
        if (tail.length() > maxChars) {
            int drop = tail.length() - maxChars / 2;
            int newline = tail.indexOf("\n", drop);
            int delete = newline >= 0 ? newline + 1 : drop;
            // Never drop the newest entry entirely, even when one long line
            // is larger than half the bound on its own.
            delete = Math.min(delete, tail.length() - entry.length());
            tail.delete(0, Math.max(0, delete));
            omitted = true;
            rewrite();
        } else {
            writer.write(entry);
            writer.flush();
        }
    }

    private void rewrite() throws IOException {
        writer.close();
        writer = new BufferedWriter(new FileWriter(file));
        if (omitted) writer.write(OMITTED);
        writer.write(tail.toString());
        writer.flush();
    }

    public synchronized void close() {
        if (writer == null) return;
        try { writer.close(); } catch (IOException ignored) {}
        writer = null;
    }
}
