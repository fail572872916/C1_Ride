package cn.c1ride.app.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Append-only journal, flushed each row and synced periodically for interrupted recovery. */
public final class RideJournal implements Closeable {
    public final File file;
    private final FileOutputStream stream;
    private final BufferedWriter writer;
    private long accumulatedMs, segmentStart, lastSync;
    private boolean active = true, closed;
    public RideJournal(File file, long wallMs, long monotonicMs) throws IOException {
        this.file = file;
        stream = new FileOutputStream(file);
        writer = new BufferedWriter(new OutputStreamWriter(stream, StandardCharsets.UTF_8));
        writer.write(RidePoint.HEADER); writer.newLine();
        segmentStart = monotonicMs;
        append(new RidePoint("start", wallMs, 0, -1, -1, -1, -1));
    }
    public boolean isActive() { return active && !closed; }
    public long elapsed(long monotonicMs) {
        return accumulatedMs + (active ? Math.max(0, monotonicMs - segmentStart) : 0);
    }
    private void append(RidePoint p) throws IOException {
        writer.write(p.csv()); writer.newLine(); writer.flush();
        if (!p.isSample() || p.elapsedMs - lastSync >= 5000) {
            stream.getFD().sync(); lastSync = p.elapsedMs;
        }
    }
    public void sample(long wallMs, long monotonicMs, int rpm, int watts, int resistance, int hr)
            throws IOException {
        if (isActive()) append(new RidePoint("sample", wallMs, elapsed(monotonicMs),
            rpm, watts, resistance, hr));
    }
    public void pause(long wallMs, long monotonicMs) throws IOException {
        if (!isActive()) return;
        accumulatedMs = elapsed(monotonicMs); active = false;
        append(new RidePoint("pause", wallMs, accumulatedMs, -1, -1, -1, -1));
    }
    public void resume(long wallMs, long monotonicMs) throws IOException {
        if (active || closed) return;
        segmentStart = monotonicMs; active = true;
        append(new RidePoint("resume", wallMs, accumulatedMs, -1, -1, -1, -1));
    }
    public void finish(long wallMs, long monotonicMs) throws IOException {
        if (closed) return;
        accumulatedMs = elapsed(monotonicMs); active = false;
        append(new RidePoint("stop", wallMs, accumulatedMs, -1, -1, -1, -1)); close();
    }
    @Override public void close() throws IOException { closed = true; writer.close(); }
    public static List<RidePoint> read(File file) throws IOException {
        List<RidePoint> points = new ArrayList<>();
        boolean completeLastLine;
        try (RandomAccessFile tail=new RandomAccessFile(file,"r")) {
            if (tail.length()==0) throw new IOException("Empty ride");
            tail.seek(tail.length()-1); completeLastLine=tail.read()=='\n';
        }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            if (!RidePoint.HEADER.equals(r.readLine())) throw new IOException("Invalid CSV header");
            String line;
            while ((line = r.readLine()) != null) {
                try { points.add(RidePoint.parse(line)); }
                catch (IllegalArgumentException error) {
                    if (r.readLine() != null || completeLastLine)
                        throw new IOException("Corrupt CSV row", error);
                }
            }
        }
        if (points.isEmpty()) throw new IOException("Empty ride");
        return points;
    }
}
