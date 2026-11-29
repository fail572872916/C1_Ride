package cn.c1ride.app.core;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

public class FeatureTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    private static final long WALL=1795939200000L;
    @Test public void onlyExplicitUnexpiredIntentStartsOnceIncludingRealZero() {
        QuickStart intent=new QuickStart();
        assertFalse(intent.accept(0,true,false));
        intent.begin(100);
        assertFalse(intent.accept(101,false,false));
        assertTrue(intent.accept(102,true,false)); // fresh zero-cadence packet is still valid
        assertFalse(intent.accept(103,true,false));
        intent.begin(200); intent.cancel();
        assertFalse(intent.accept(201,true,false));
        intent.begin(300);
        assertFalse(intent.accept(300+QuickStart.TIMEOUT_MS,true,false));
        intent.begin(400);
        assertFalse(intent.accept(401,true,true));
        assertFalse(intent.pending());
    }
    @Test public void targetsPauseSkipMissedSlotsAndDeliverGoalOnce() {
        RideTargets plan=new RideTargets();
        plan.configure(new RideTargets.Config(1,true,15,15,true),0); plan.begin();
        assertNull(plan.poll(false,15000));
        assertEquals(RideTargets.FAST,plan.poll(true,15000));
        assertNull(plan.poll(true,15001));
        assertNull(plan.poll(true,41000)); // overdue easy phase isn't replayed
        assertEquals(RideTargets.GOAL,plan.poll(true,60000));
        assertNull(plan.poll(true,60001));
        plan.configure(new RideTargets.Config(1,false,15,15,false),120000);
        assertNull(plan.poll(true,120001)); // editing a past target has no backlog
    }
    @Test public void overdueGoalDoesNotInterruptCurrentVideo() {
        RideTargets plan=new RideTargets();
        plan.configure(new RideTargets.Config(1,false,180,60,true),0);
        assertNull(plan.poll(true,90000));
        assertNull(plan.poll(true,91000));
        assertTrue(plan.status(90000).contains("已完成"));
    }
    private RidePoint point(String kind,long wall,long elapsed,int rpm,int watts,int heart) {
        return new RidePoint(kind,wall,elapsed,rpm,watts,3,heart);
    }
    @Test public void analysisPreservesGapsZeroesAndPauseBoundaries() {
        List<RidePoint> points=Arrays.asList(point("start",WALL,0,-1,-1,-1),
            point("sample",WALL+1000,1000,0,0,-1),point("sample",WALL+2000,2000,60,120,100),
            point("sample",WALL+3000,3000,-1,-1,-1),point("pause",WALL+4000,4000,-1,-1,-1),
            point("resume",WALL+14000,4000,-1,-1,-1),point("sample",WALL+15000,5000,90,180,120),
            point("stop",WALL+16000,6000,-1,-1,-1));
        RideAnalysis analysis=new RideAnalysis(points);
        assertEquals(50,analysis.cadenceMean,0.001); assertEquals(100,analysis.powerMean,0.001);
        assertEquals(110,analysis.heartMean,0.001); assertEquals(6000,analysis.elapsedMs);
        assertTrue(RideAnalysis.joins(points.get(1),points.get(2),0));
        assertFalse(RideAnalysis.joins(points.get(2),points.get(3),0));
        assertFalse(RideAnalysis.joins(points.get(5),points.get(6),0));
        assertFalse(analysis.interrupted);
        RideAnalysis compact=new RideAnalysis(points,false);
        assertTrue(compact.points.isEmpty()); assertEquals(analysis.powerMean,compact.powerMean,0);
    }
    @Test public void weeklyTotalsUseMondayLocalStartAndActiveTime() {
        TimeZone zone=TimeZone.getTimeZone("Asia/Shanghai");
        Calendar monday=Calendar.getInstance(zone); monday.clear(); monday.set(2026,Calendar.NOVEMBER,23);
        assertEquals(monday.getTimeInMillis(),RideAnalysis.weekStart(WALL,zone));
        RideAnalysis ride=new RideAnalysis(Arrays.asList(point("start",WALL,0,-1,-1,-1),point("stop",WALL+90000,60000,-1,-1,-1)));
        List<RideAnalysis.Week> weeks=RideAnalysis.weeks(Arrays.asList(ride),WALL,zone,8);
        assertEquals(60000,weeks.get(7).elapsedMs); assertEquals(1,weeks.get(7).count);
        assertEquals(0,weeks.get(6).elapsedMs);
    }
    @Test public void pcmKeysIsolateVoiceSpeedModelAndWordsAndDetectTruncation() throws Exception {
        File cache=folder.newFolder("voice"); VoiceCache voice=new VoiceCache(cache,4096);
        String key=voice.key("model-v1",3,95,"开始骑行。");
        assertNotEquals(key,voice.key("model-v1",4,95,"开始骑行。"));
        assertNotEquals(key,voice.key("model-v1",3,105,"开始骑行。"));
        assertNotEquals(key,voice.key("model-v2",3,95,"开始骑行。"));
        voice.write(key,new VoiceCache.Clip(new float[]{0,.5f,-.5f},24000));
        assertArrayEquals(new float[]{0,.5f,-.5f},voice.read(key).samples,0);
        Files.write(new File(cache,key+".pcm").toPath(),new byte[]{1,2});
        assertNull(voice.read(key));
        assertEquals(Arrays.asList("用时1分。","踏频0转。","功率0瓦。"),VoiceCache.sentences("用时1分。踏频0转。功率0瓦。"));
    }
    @Test public void voiceCacheBudgetEvictsOldAudio() throws Exception {
        File cache=folder.newFolder("bounded"); VoiceCache voice=new VoiceCache(cache,16);
        String a=voice.key("m",3,95,"一。"),b=voice.key("m",3,95,"二。");
        VoiceCache.Clip clip=new VoiceCache.Clip(new float[]{.1f},24000);
        voice.write(a,clip); assertTrue(new File(cache,a+".pcm").setLastModified(1));
        voice.write(b,clip); assertNull(voice.read(a)); assertNotNull(voice.read(b));
    }
    private File ride(File dir,String name,long wall) throws Exception {
        File csv=new File(dir,name); RideJournal journal=new RideJournal(csv,wall,0);
        journal.sample(wall+1000,1000,0,0,3,-1); journal.pause(wall+2000,2000);
        journal.resume(wall+12000,12000); journal.sample(wall+13000,13000,60,120,3,125);
        journal.finish(wall+14000,14000); return csv;
    }
    private byte[] archive(List<File> files) throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream(); RideBackup.write(out,files); return out.toByteArray();
    }
    @Test public void backupRoundTripPreservesBytesAndFitAndSkipsDuplicates() throws Exception {
        File source=folder.newFolder("source"), target=folder.newFolder("target"), cache=folder.newFolder("staging");
        File csv=ride(source,"ride-a.csv",WALL); byte[] zip=archive(Arrays.asList(csv));
        try (RideBackup.Plan plan=RideBackup.stage(new ByteArrayInputStream(zip),cache)) {
            assertEquals(1,plan.count()); assertEquals(1,plan.restore(target).imported);
        }
        File restored=new File(target,csv.getName()); assertEquals(RideBackup.sha256(csv),RideBackup.sha256(restored));
        File first=new File(source,"a.fit"), second=new File(target,"b.fit");
        FitExporter.write(first,RideJournal.read(csv)); FitExporter.write(second,RideJournal.read(restored));
        assertArrayEquals(Files.readAllBytes(first.toPath()),Files.readAllBytes(second.toPath()));
        try (RideBackup.Plan plan=RideBackup.stage(new ByteArrayInputStream(zip),cache)) {
            RideBackup.Result result=plan.restore(target); assertEquals(0,result.imported); assertEquals(1,result.duplicates);
        }
        assertEquals(0,cache.list().length);
    }
    @Test public void sameNameDifferentRideIsRenamedWithoutOverwriting() throws Exception {
        File source=folder.newFolder("same-source"), target=folder.newFolder("same-target");
        File old=ride(target,"ride-a.csv",WALL), incoming=ride(source,"ride-a.csv",WALL+600000);
        String original=RideBackup.sha256(old);
        try (RideBackup.Plan plan=RideBackup.stage(new ByteArrayInputStream(archive(Arrays.asList(incoming))),folder.newFolder("same-cache"))) {
            RideBackup.Result result=plan.restore(target); assertEquals(1,result.imported); assertEquals(1,result.renamed);
        }
        assertEquals(original,RideBackup.sha256(old));
        assertEquals(RideBackup.sha256(incoming),RideBackup.sha256(new File(target,"ride-a-import-1.csv")));
    }
    private byte[] zipEntries(Map<String,byte[]> entries) throws Exception {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try (ZipOutputStream zip=new ZipOutputStream(bytes)) {
            for (Map.Entry<String,byte[]> e:entries.entrySet()) { zip.putNextEntry(new ZipEntry(e.getKey())); zip.write(e.getValue()); zip.closeEntry(); }
        }
        return bytes.toByteArray();
    }
    @Test public void traversalAndHashCorruptionNeverTouchExistingHistory() throws Exception {
        File cache=folder.newFolder("bad-cache"), original=ride(folder.newFolder("original"),"ride.csv",WALL);
        String hash=RideBackup.sha256(original);
        Map<String,byte[]> entries=new LinkedHashMap<>(); entries.put("../escape.csv",new byte[]{1});
        try { RideBackup.stage(new ByteArrayInputStream(zipEntries(entries)),cache); fail(); } catch (IOException expected) {}
        assertFalse(new File(cache.getParentFile(),"escape.csv").exists());
        entries.clear();
        String manifest="C1RIDE_BACKUP\t1\n"+String.join("",Collections.nCopies(64,"0"))+"\t"+original.length()+"\tride.csv\n";
        entries.put("manifest.tsv",manifest.getBytes(StandardCharsets.UTF_8));
        entries.put("rides/ride.csv",Files.readAllBytes(original.toPath()));
        try { RideBackup.stage(new ByteArrayInputStream(zipEntries(entries)),cache); fail(); } catch (IOException expected) {}
        assertEquals(hash,RideBackup.sha256(original)); assertEquals(0,cache.list().length);
    }
    @Test public void interruptedTailAndWallClockAdjustmentRemainRecoverable() throws Exception {
        File source=folder.newFolder("interrupted-source"), csv=new File(source,"interrupted.csv");
        try (RideJournal journal=new RideJournal(csv,WALL,0)) { journal.sample(WALL-1000,1000,0,0,3,-1); }
        try (FileWriter out=new FileWriter(csv,true)) { out.write("sample,partial"); }
        File dest=folder.newFolder("interrupted-dest");
        try (RideBackup.Plan plan=RideBackup.stage(new ByteArrayInputStream(archive(Arrays.asList(csv))),folder.newFolder("interrupted-cache"))) {
            assertEquals(1,plan.restore(dest).imported);
        }
        assertEquals(RideBackup.sha256(csv),RideBackup.sha256(new File(dest,csv.getName())));
        assertTrue(new RideAnalysis(RideJournal.read(new File(dest,csv.getName()))).interrupted);
    }
}
