package cn.c1ride.app.core;

import org.junit.Test;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

public class RecordingTest {
    private static final long WALL=1795939200000L;
    private File evidence(String name) throws IOException {
        File dir=new File("build/test-evidence");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("Cannot create evidence folder");
        return new File(dir,name);
    }
    @Test public void pauseExcludedAndFitPreservesSensorData() throws Exception {
        File csv=evidence("paused-heart.csv"), fit=evidence("paused-heart.fit");
        RideJournal journal=new RideJournal(csv,WALL,100);
        journal.sample(WALL+1000,1100,60,100,3,120);
        journal.pause(WALL+2000,2100);
        journal.sample(WALL+5000,5100,99,999,3,180);
        journal.resume(WALL+12000,12100);
        journal.sample(WALL+13000,13100,70,150,3,130);
        journal.finish(WALL+14000,14100);
        List<RidePoint> rows=RideJournal.read(csv);
        assertEquals(6,rows.size());
        assertEquals(4000,rows.get(rows.size()-1).elapsedMs);
        assertEquals(2,rows.stream().filter(RidePoint::isSample).count());
        FitExporter.write(fit,rows);
        byte[] bytes=Files.readAllBytes(fit.toPath());
        assertEquals(14,bytes[0]);
        assertEquals(0,FitExporter.crc(bytes));
        assertEquals(0,FitExporter.crc(Arrays.copyOfRange(bytes,0,14)));
    }
    @Test public void interruptedFileKeepsMissingSensors() throws Exception {
        File csv=evidence("interrupted.csv"), fit=evidence("interrupted.fit");
        RideJournal journal=new RideJournal(csv,WALL,0);
        journal.sample(WALL+1000,1000,0,0,3,-1);
        journal.sample(WALL+2000,2000,-1,-1,-1,-1);
        journal.close();
        try (FileWriter out=new FileWriter(csv,true)) { out.write("sample,partial"); }
        List<RidePoint> rows=RideJournal.read(csv);
        assertEquals(3,rows.size());
        assertEquals(-1,rows.get(2).heart);
        assertEquals(-1,rows.get(2).power);
        FitExporter.write(fit,rows);
        assertEquals(0,FitExporter.crc(Files.readAllBytes(fit.toPath())));
    }
    @Test(expected=IOException.class) public void interiorCorruptionIsNotSilentlySkipped() throws Exception {
        File csv=evidence("corrupt.csv");
        Files.write(csv.toPath(),(RidePoint.HEADER+"\nbroken\nsample,"+WALL+",1000,1,2,3,\n").getBytes("UTF-8"));
        RideJournal.read(csv);
    }
}
