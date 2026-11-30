package cn.c1ride.app.core;

import org.junit.Test;
import static org.junit.Assert.*;

public final class SensorScanTest {
    @Test public void heartAdvertisementDoesNotRequireAKnownName() {
        assertTrue(SensorScan.recommends(true,null,true));
        assertTrue(SensorScan.recommends(true,"Renamed watch",true));
        assertFalse(SensorScan.recommends(true,"Renamed watch",false));
        assertFalse(SensorScan.recommends(true,null,false));
    }
    @Test public void keepNameCandidatesButDoNotBroadenBikeScan() {
        assertTrue(SensorScan.recommends(true,"Amazfit GTR 4",false));
        assertTrue(SensorScan.recommends(true,"zepp",false));
        assertTrue(SensorScan.recommends(false,"Keep_C1_Lite-123",false));
        assertFalse(SensorScan.recommends(false,"Amazfit GTR 4",true));
        assertFalse(SensorScan.recommends(false,"Other bike",true));
    }
    @Test public void distinguishesNoAdvertisementsFromFilteredAdvertisements() {
        String none=new SensorScan(true,false,false,0,0,null).message();
        String filtered=new SensorScan(true,false,false,4,0,null).message();
        assertTrue(none.contains("未收到 BLE 广播"));
        assertTrue(filtered.contains("发现 4 台 BLE 设备"));
        assertTrue(filtered.contains("显示全部 BLE 设备"));
        assertFalse(filtered.contains("未收到 BLE 广播"));
    }
    @Test public void expandedResultsRemainUnverifiedAndFailureTakesPriority() {
        String expanded=new SensorScan(true,false,true,4,0,null).message();
        assertTrue(expanded.contains("连接后才会检查"));
        assertFalse(expanded.contains("已连接"));
        assertEquals("请打开蓝牙",new SensorScan(true,false,true,4,1,"请打开蓝牙").message());
        assertFalse(new SensorScan(false,false,true,4,1,null).allDevices);
    }
}
