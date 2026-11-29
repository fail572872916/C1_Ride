package cn.c1ride.app.core;

/** Bluetooth Heart Rate Measurement (0x2A37), independent of watch brand. */
public final class HeartRateProtocol {
    private HeartRateProtocol() {}
    public static int decode(byte[] packet) {
        if (packet == null || packet.length < 2) return -1;
        int flags = packet[0] & 255;
        if ((flags & 4) != 0 && (flags & 2) == 0) return -1;
        boolean wide = (flags & 1) != 0;
        if (wide && packet.length < 3) return -1;
        int bpm = packet[1] & 255;
        if (wide) bpm |= (packet[2] & 255) << 8;
        return bpm > 0 && bpm < 255 ? bpm : -1;
    }
}
