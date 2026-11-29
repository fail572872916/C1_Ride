package cn.c1ride.app.core;

import org.junit.Test;
import static org.junit.Assert.*;

public class SpeechPlanTest {
    @Test public void conciseSpeechRetainsUnitsZerosSelectionAndMissingValues() {
        assertEquals("用时30秒。踏频0转每分。功率0瓦。",SpeechPlan.concise(30000,true,true,0,0,-1,SpeechPlan.ALL));
        assertEquals("已暂停。用时1分。心率125次每分。",SpeechPlan.concise(60000,true,false,60,100,125,SpeechPlan.HEART));
        assertEquals("尚未开骑。等待读数。",SpeechPlan.concise(0,false,false,-1,-1,0,SpeechPlan.ALL));
    }
    @Test public void realZerosAreSpokenButMissingHeartIsSkipped() {
        assertEquals("骑行用时30秒。踏频每分钟0转。功率0瓦。",
            SpeechPlan.summary(30000,true,true,0,0,-1,SpeechPlan.ALL));
    }
    @Test public void staleSensorsNeverBecomeZeroOrOldNumbers() {
        assertEquals("骑行用时1分。等待有效骑行数据。",
            SpeechPlan.summary(60000,true,true,-1,-1,-1,SpeechPlan.ALL));
        assertEquals("尚未开始骑行。等待有效骑行数据。",
            SpeechPlan.summary(0,false,false,-1,-1,0,SpeechPlan.ALL));
    }
    @Test public void selectionAndPausedWordingAreHonored() {
        assertEquals("骑行已暂停。骑行用时1小时2分3秒。心率每分钟125次。",
            SpeechPlan.summary(3723000,true,false,60,100,125,SpeechPlan.HEART));
        assertEquals("骑行用时1分。",SpeechPlan.summary(60000,true,true,60,100,125,0));
    }
    @Test public void scheduleUsesActiveTimeAndSkipsBacklog() {
        SpeechPlan.Schedule schedule=new SpeechPlan.Schedule(); schedule.reset(0,30);
        assertFalse(schedule.due(true,true,29999));
        assertFalse(schedule.due(true,false,30000));
        assertTrue(schedule.due(true,true,30000));
        assertFalse(schedule.due(true,true,30000));
        assertTrue(schedule.due(true,true,140000));
        assertFalse(schedule.due(true,true,140001));
        assertTrue(schedule.due(true,true,170000));
    }
    @Test public void togglingAndIntervalChangesRestartCountdown() {
        SpeechPlan.Schedule schedule=new SpeechPlan.Schedule(); schedule.reset(10000,60);
        assertFalse(schedule.due(false,true,70000));
        schedule.reset(70000,180);
        assertFalse(schedule.due(true,true,249999));
        assertTrue(schedule.due(true,true,250000));
        assertEquals(60,SpeechPlan.validInterval(-1));
    }
}
