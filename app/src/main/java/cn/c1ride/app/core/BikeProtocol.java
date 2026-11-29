package cn.c1ride.app.core;

/**
 * C1 Lite legacy protocol ported from qdomyos-zwift keepbike (GPL-3.0).
 * See THIRD_PARTY_NOTICES.md for the exact source commit.
 */
public final class BikeProtocol {
    private BikeProtocol() {}
    public static final String[] INITIALIZATION = {
        "014bf6002e353664613432616464303663393938",
        "0145013531303935313934640036623321c8",
        "014502633866656365353736386366333330",
        "01500334", "0153210000",
        "045322000080", "045322000080", "045322000080", "01532a0000"
    };
    public static final byte[] POLL = hex("0153230000");
    public static final class Reading {
        public final int cadence, power, resistance;
        public Reading(int cadence, int power, int resistance) {
            this.cadence = cadence; this.power = power; this.resistance = resistance;
        }
    }
    public static Reading decode(byte[] packet) {
        if (packet == null || packet.length != 20 || (packet[0] & 255) != 2
                || (packet[1] & 255) != 0x53 || (packet[2] & 255) != 0x23) return null;
        int cadence = packet[16] & 255;
        int power = ((packet[17] & 255) << 8) | (packet[18] & 255);
        if (cadence==255 || (packet[14] & 255)==255 || power==65535) return null;
        return new Reading(cadence, cadence == 0 ? 0 : power, packet[14] & 255);
    }
    public static byte[] hex(String value) {
        if (value.length() % 2 != 0) throw new IllegalArgumentException("Odd hex length");
        byte[] out = new byte[value.length() / 2];
        for (int i = 0; i < out.length; i++)
            out[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        return out;
    }
}
