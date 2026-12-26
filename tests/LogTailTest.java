import com.winlator.cmod.core.LogTail;
import java.nio.file.*;

public class LogTailTest {
 public static void main(String[] args)throws Exception {
    Path dir=Files.createTempDirectory("pw-logtail");
    try {
        // A short log is kept verbatim, with no omission marker.
        Path small=dir.resolve("small.txt");
        try(LogTailCloseable log=new LogTailCloseable(new LogTail(small.toFile(),8192))){
            log.tail.append("first line");
            log.tail.append("second line");
        }
        if(!Files.readString(small).equals("first line\nsecond line\n"))
            throw new AssertionError("short log changed");

        // A long log keeps the tail, drops the head and stays bounded.
        Path large=dir.resolve("large.txt");
        int lines=400;
        try(LogTailCloseable log=new LogTailCloseable(new LogTail(large.toFile(),8192))){
            for(int i=0;i<lines;i++)
                log.tail.append("line "+i+" "+"x".repeat(80));
            // The file must already hold the recent tail before close, so a
            // killed session still leaves a useful log behind.
            String during=Files.readString(large);
            if(!during.contains("line "+(lines-1)+" "))
                throw new AssertionError("tail missing before close");
        }
        String kept=Files.readString(large);
        if(kept.length()>8192+64)throw new AssertionError("log not bounded: "+kept.length());
        if(!kept.startsWith("[earlier log lines omitted]\n"))
            throw new AssertionError("omission marker missing");
        if(kept.contains("line 0 "))throw new AssertionError("head was kept");
        if(!kept.contains("line "+(lines-1)+" "))throw new AssertionError("tail was lost");
        if(kept.indexOf("line 390 ")<0
           || kept.indexOf("line 390 ")>kept.indexOf("line "+(lines-1)+" "))
            throw new AssertionError("log order changed");

        // Appending after close is a no-op, not a crash or a reopened file.
        LogTail closed=new LogTail(dir.resolve("closed.txt").toFile(),8192);
        closed.append("kept");
        closed.close();
        closed.append("dropped");
        if(!Files.readString(dir.resolve("closed.txt")).equals("kept\n"))
            throw new AssertionError("append after close");

        // One long line larger than half a small bound must not vanish.
        Path single=dir.resolve("single.txt");
        try(LogTailCloseable log=new LogTailCloseable(new LogTail(single.toFile(),4096))){
            log.tail.append("y".repeat(5000));
        }
        String singleKept=Files.readString(single);
        if(!singleKept.contains("y".repeat(100)) || singleKept.length()>4096+64)
            throw new AssertionError("single long line lost or unbounded: "+singleKept.length());

        if(!LogTail.readRecent(small.toFile(),4096).equals("first line\nsecond line\n"))
            throw new AssertionError("short log read");
        Path legacy=dir.resolve("legacy.txt");
        Files.writeString(legacy,"old".repeat(10000)+"🚀".repeat(3000)+"Failed to load steamui.dll");
        String recent=LogTail.readRecent(legacy.toFile(),4096);
        if(recent.length()>4096 || !recent.endsWith("Failed to load steamui.dll")
            || recent.contains("\ufffd") || !recent.startsWith("[earlier log lines omitted]"))
            throw new AssertionError("legacy log truncation");

        System.out.println("Log tail, bound, marker and close checks passed");
    } finally {
        try(var paths=Files.walk(dir)){
            for(Path p:paths.sorted(java.util.Comparator.reverseOrder()).toList())Files.delete(p);
        }
    }
 }
 private record LogTailCloseable(LogTail tail) implements AutoCloseable {
    public void close(){tail.close();}
 }
}
