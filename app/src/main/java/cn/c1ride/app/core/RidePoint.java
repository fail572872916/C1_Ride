package cn.c1ride.app.core;

public final class RidePoint {
    public static final String HEADER =
        "kind,timestamp_ms,elapsed_ms,cadence_rpm,power_w,resistance,heart_bpm";
    public final String kind;
    public final long timestampMs, elapsedMs;
    public final int cadence, power, resistance, heart;
    public RidePoint(String kind, long timestampMs, long elapsedMs,
                     int cadence, int power, int resistance, int heart) {
        this.kind = kind; this.timestampMs = timestampMs; this.elapsedMs = elapsedMs;
        this.cadence = cadence; this.power = power; this.resistance = resistance; this.heart = heart;
    }
    public boolean isSample() { return "sample".equals(kind); }
    private static String optional(int n) { return n < 0 ? "" : Integer.toString(n); }
    public String csv() {
        return kind + "," + timestampMs + "," + elapsedMs + "," + optional(cadence)
            + "," + optional(power) + "," + optional(resistance) + "," + optional(heart);
    }
    public static RidePoint parse(String line) {
        String[] v = line.split(",", -1);
        if (v.length != 7 || !("sample".equals(v[0]) || "start".equals(v[0])
                || "resume".equals(v[0]) || "pause".equals(v[0]) || "stop".equals(v[0])))
            throw new IllegalArgumentException("Invalid ride row");
        long wall = Long.parseLong(v[1]), elapsed = Long.parseLong(v[2]);
        if (wall < 0 || elapsed < 0) throw new IllegalArgumentException("Invalid time");
        int[] values = new int[4];
        for (int i = 0; i < 4; i++) {
            values[i] = v[i + 3].isEmpty() ? -1 : Integer.parseInt(v[i + 3]);
            if (values[i] < -1 || values[i] > (i == 1 ? 65534 : 254))
                throw new IllegalArgumentException("Invalid metric");
        }
        return new RidePoint(v[0], wall, elapsed, values[0], values[1], values[2], values[3]);
    }
}
