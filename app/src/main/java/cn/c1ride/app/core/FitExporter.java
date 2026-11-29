package cn.c1ride.app.core;

import java.io.*;
import java.util.*;

/** FIT activity writer. Missing sensors are invalid values; no distance or GPS is fabricated. */
public final class FitExporter {
    private final ByteArrayOutputStream data = new ByteArrayOutputStream();
    private static final long FIT_EPOCH = 631065600000L;
    private FitExporter() {}
    private void u(long n, int size) {
        for (int i = 0; i < size; i++) data.write((int) (n >>> (8 * i)) & 255);
    }
    private void definition(int local, int global, int... fields) {
        u(0x40 | local, 1); u(0, 1); u(0, 1); u(global, 2); u(fields.length / 3, 1);
        for (int f : fields) u(f, 1);
    }
    private static long stamp(long ms) { return Math.max(0, (ms - FIT_EPOCH) / 1000); }
    private static int optional(int n, int invalid) { return n < 0 ? invalid : n; }
    public static int crc(byte[] bytes) {
        int crc = 0;
        for (byte b : bytes) {
            crc ^= b & 255;
            for (int i = 0; i < 8; i++) crc = (crc & 1) != 0 ? (crc >>> 1) ^ 0xA001 : crc >>> 1;
        }
        return crc & 65535;
    }
    public static synchronized void write(File file, List<RidePoint> points) throws IOException {
        if (points.isEmpty()) throw new IOException("Empty ride");
        FitExporter w = new FitExporter();
        RidePoint first = points.get(0), last = points.get(points.size() - 1);
        w.definition(0, 0, 0,1,0, 1,2,0x84, 2,2,0x84, 3,4,0x8C, 4,4,0x86);
        w.u(0,1); w.u(4,1); w.u(255,2); w.u(1,2); w.u(1,4); w.u(stamp(first.timestampMs),4);
        w.definition(1, 20, 253,4,0x86, 3,1,2, 4,1,2, 7,2,0x84, 10,1,2);
        w.definition(2, 21, 253,4,0x86, 0,1,0, 1,1,0, 4,1,2);
        long wattsSum = 0, hrSum = 0, wattsN = 0, hrN = 0;
        int maxWatts = -1, maxHr = -1;
        boolean running = false;
        for (RidePoint p : points) {
            if (p.isSample()) {
                w.u(1,1); w.u(stamp(p.timestampMs),4); w.u(optional(p.heart,255),1);
                w.u(optional(p.cadence,255),1); w.u(optional(p.power,65535),2);
                w.u(optional(p.resistance,255),1);
                if (p.power >= 0) { wattsSum += p.power; wattsN++; maxWatts = Math.max(maxWatts,p.power); }
                if (p.heart >= 0) { hrSum += p.heart; hrN++; maxHr = Math.max(maxHr,p.heart); }
            } else {
                running = "start".equals(p.kind) || "resume".equals(p.kind);
                w.u(2,1); w.u(stamp(p.timestampMs),4); w.u(0,1); w.u(running ? 0 : 1,1); w.u(0,1);
            }
        }
        if (running) {
            w.u(2,1); w.u(stamp(last.timestampMs),4); w.u(0,1); w.u(1,1); w.u(0,1);
        }
        w.definition(5, 19, 254,2,0x84, 253,4,0x86, 2,4,0x86, 0,1,0, 1,1,0,
            7,4,0x86, 8,4,0x86, 23,1,0, 24,1,0, 25,1,0, 39,1,0);
        w.u(5,1); w.u(0,2); w.u(stamp(last.timestampMs),4); w.u(stamp(first.timestampMs),4);
        w.u(9,1); w.u(1,1);
        w.u(Math.max(0,last.timestampMs-first.timestampMs),4); w.u(last.elapsedMs,4);
        w.u(0,1); w.u(0,1); w.u(2,1); w.u(6,1);
        w.definition(3, 18, 253,4,0x86, 2,4,0x86, 5,1,0, 6,1,0,
            7,4,0x86, 8,4,0x86, 16,1,2, 17,1,2, 20,2,0x84, 21,2,0x84, 25,2,0x84, 26,2,0x84);
        w.u(3,1); w.u(stamp(last.timestampMs),4); w.u(stamp(first.timestampMs),4);
        w.u(2,1); w.u(6,1);
        w.u(Math.max(0,last.timestampMs-first.timestampMs),4); w.u(last.elapsedMs,4);
        w.u(hrN == 0 ? 255 : Math.round((double)hrSum/hrN),1); w.u(optional(maxHr,255),1);
        w.u(wattsN == 0 ? 65535 : Math.round((double)wattsSum/wattsN),2);
        w.u(optional(maxWatts,65535),2);
        w.u(0,2); w.u(1,2);
        w.definition(4, 34, 253,4,0x86, 0,4,0x86, 1,2,0x84, 2,1,0, 3,1,0, 4,1,0);
        w.u(4,1); w.u(stamp(last.timestampMs),4); w.u(last.elapsedMs,4);
        w.u(1,2); w.u(0,1); w.u(26,1); w.u(1,1);
        byte[] body = w.data.toByteArray();
        w.data.reset();
        w.u(14,1); w.u(0x20,1); w.u(2184,2); w.u(body.length,4);
        w.u('.',1); w.u('F',1); w.u('I',1); w.u('T',1);
        w.u(crc(w.data.toByteArray()),2); w.data.write(body);
        w.u(crc(w.data.toByteArray()),2);
        File temp = new File(file.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(w.data.toByteArray()); out.getFD().sync();
        }
        try {
            java.nio.file.Files.move(temp.toPath(),file.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException error) {
            java.nio.file.Files.move(temp.toPath(),file.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
