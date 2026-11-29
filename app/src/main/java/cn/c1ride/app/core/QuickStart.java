package cn.c1ride.app.core;

/** Explicit user intent expires; a late BLE frame must never start a forgotten ride. */
public final class QuickStart {
    public static final long TIMEOUT_MS=45000;
    private long deadline=-1;
    public void begin(long now) { deadline=now+TIMEOUT_MS; }
    public void cancel() { deadline=-1; }
    public boolean pending() { return deadline>=0; }
    public boolean expire(long now) {
        if (!pending() || now<deadline) return false;
        cancel(); return true;
    }
    public boolean accept(long now,boolean validReading,boolean hasRide) {
        if (!pending()) return false;
        if (now>=deadline || hasRide) { cancel(); return false; }
        if (!validReading) return false;
        cancel(); return true;
    }
}
