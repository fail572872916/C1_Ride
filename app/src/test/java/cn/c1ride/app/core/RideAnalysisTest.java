package cn.c1ride.app.core;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public final class RideAnalysisTest {
    @Test public void summariesCountRealZeroAndExcludeEventsAndMissing() {
        RideAnalysis ride=new RideAnalysis(Arrays.asList(
            new RidePoint("start",100,0,99,999,1,199),
            new RidePoint("sample",100,0,0,0,1,-1),
            new RidePoint("sample",1100,1000,60,100,1,120),
            new RidePoint("pause",1200,1100,90,300,1,160),
            new RidePoint("resume",4000,1100,-1,-1,-1,-1),
            new RidePoint("sample",4100,1200,-1,-1,-1,-1),
            new RidePoint("stop",4200,1300,-1,-1,-1,-1)),false);
        assertEquals(3,ride.sampleCount); assertEquals(2,ride.validCount(0)); assertEquals(1,ride.validCount(2));
        assertEquals(60,ride.maximum(0)); assertEquals(100,ride.maximum(1)); assertEquals(120,ride.maximum(2));
        assertEquals(30,ride.cadenceMean,0); assertEquals(50,ride.powerMean,0); assertEquals(120,ride.heartMean,0);
        assertTrue(ride.points.isEmpty()); assertFalse(ride.interrupted);
    }
    @Test public void missingAndInterruptedDoNotInventPeaks() {
        RideAnalysis ride=new RideAnalysis(Arrays.asList(
            new RidePoint("start",100,0,-1,-1,-1,-1),new RidePoint("sample",1100,1000,-1,0,-1,-1)));
        assertEquals(1,ride.sampleCount); assertEquals(0,ride.validCount(0)); assertEquals(-1,ride.maximum(0));
        assertEquals(0,ride.maximum(1)); assertTrue(Double.isNaN(ride.heartMean)); assertTrue(ride.interrupted);
    }
}
