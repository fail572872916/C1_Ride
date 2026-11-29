package cn.c1ride.app.core;

import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class ProtocolTest {
    @Test public void replaysActualQzCapture() throws Exception {
        int count=0, moving=0, stopped=0;
        try (BufferedReader r=new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream("/c1-replay.tsv"),StandardCharsets.UTF_8))) {
            String line;
            while ((line=r.readLine())!=null) {
                String[] f=line.split("\t");
                BikeProtocol.Reading reading=BikeProtocol.decode(BikeProtocol.hex(f[0]));
                assertNotNull(reading);
                assertEquals(Integer.parseInt(f[1]),reading.cadence);
                assertEquals(Integer.parseInt(f[2]),reading.power);
                assertEquals(Integer.parseInt(f[3]),reading.resistance);
                count++; if (reading.cadence>0) moving++; else stopped++;
            }
        }
        assertTrue(count>100); assertTrue(moving>10); assertTrue(stopped>10);
    }
    @Test public void rejectsOtherCommandsAndPartialPackets() {
        assertNull(BikeProtocol.decode(null));
        assertNull(BikeProtocol.decode(BikeProtocol.hex("025323")));
        assertNull(BikeProtocol.decode(BikeProtocol.hex("025322000e800000007e04070004030000000001")));
        assertNull(BikeProtocol.decode(new byte[20]));
    }
    @Test public void unsignedFieldsAndStoppedPower() {
        byte[] packet=BikeProtocol.hex("025323000e800000007e04070004030000000001");
        packet[16]=(byte)200; packet[17]=1; packet[18]=44;
        assertEquals(200,BikeProtocol.decode(packet).cadence);
        assertEquals(300,BikeProtocol.decode(packet).power);
        packet[16]=0;
        assertEquals(0,BikeProtocol.decode(packet).power);
    }
    @Test public void heartRateFlagsAndContact() {
        assertEquals(72,HeartRateProtocol.decode(new byte[]{0,72}));
        assertEquals(200,HeartRateProtocol.decode(new byte[]{1,(byte)200,0}));
        assertEquals(90,HeartRateProtocol.decode(new byte[]{6,90}));
        assertEquals(-1,HeartRateProtocol.decode(new byte[]{4,90}));
        assertEquals(-1,HeartRateProtocol.decode(new byte[]{1,90}));
        assertEquals(-1,HeartRateProtocol.decode(new byte[]{0,0}));
        assertEquals(-1,HeartRateProtocol.decode(new byte[]{1,44,1}));
    }
}
