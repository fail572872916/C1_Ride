package cn.c1ride.app.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.*;
import java.util.*;

/** Bounded, app-private PCM cache. Keys include model, voice, speed and exact words. */
public final class VoiceCache {
    private static final int MAGIC=0x43315031, MAX_SAMPLES=24000*60;
    private final File directory;
    private final long budget;
    public static final class Clip {
        public final float[] samples;
        public final int rate;
        public Clip(float[] samples,int rate) { this.samples=samples; this.rate=rate; }
    }
    public VoiceCache(File directory,long budget) { this.directory=directory; this.budget=budget; }
    public String key(String model,int speaker,int speed,String words) {
        try {
            byte[] bytes=MessageDigest.getInstance("SHA-256").digest(
                (model+"\n"+speaker+"\n"+speed+"\n"+words).getBytes(StandardCharsets.UTF_8));
            StringBuilder key=new StringBuilder();
            for (byte b:bytes) key.append(String.format(Locale.ROOT,"%02x",b&255));
            return key.toString();
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    private File file(String key) {
        if (!key.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Invalid cache key");
        return new File(directory,key+".pcm");
    }
    public synchronized Clip read(String key) {
        File f=file(key);
        try (DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            if (in.readInt()!=MAGIC) throw new IOException("Invalid PCM");
            int rate=in.readInt(), count=in.readInt();
            if (rate<8000 || rate>96000 || count<=0 || count>MAX_SAMPLES || f.length()!=12L+count*4L)
                throw new IOException("Invalid PCM size");
            float[] samples=new float[count];
            for (int i=0;i<count;i++) {
                samples[i]=in.readFloat();
                if (!Float.isFinite(samples[i])) throw new IOException("Invalid PCM sample");
            }
            f.setLastModified(System.currentTimeMillis()); return new Clip(samples,rate);
        } catch (IOException error) { if (f.exists()) f.delete(); return null; }
    }
    public synchronized void write(String key,Clip clip) throws IOException {
        if (clip.samples.length<=0 || clip.samples.length>MAX_SAMPLES || clip.rate<8000 || clip.rate>96000) return;
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot create voice cache");
        File target=file(key), temporary=File.createTempFile("pcm-",".tmp",directory);
        try {
            try (DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(temporary)))) {
                out.writeInt(MAGIC); out.writeInt(clip.rate); out.writeInt(clip.samples.length);
                for (float sample:clip.samples) {
                    if (!Float.isFinite(sample)) throw new IOException("Invalid PCM sample");
                    out.writeFloat(sample);
                }
            }
            Files.move(temporary.toPath(),target.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            File[] files=directory.listFiles((d,n) -> n.endsWith(".pcm"));
            if (files==null) return;
            Arrays.sort(files,Comparator.comparingLong(File::lastModified));
            long total=0; for (File f:files) total+=f.length();
            for (File f:files) { if (total<=budget) break; long length=f.length(); if (f.delete()) total-=length; }
        } finally { temporary.delete(); }
    }
    public static List<String> sentences(String text) {
        List<String> result=new ArrayList<>(); StringBuilder part=new StringBuilder();
        for (int i=0;i<text.length();i++) {
            char c=text.charAt(i); part.append(c);
            if ("。！？!?".indexOf(c)>=0) { result.add(part.toString()); part.setLength(0); }
        }
        if (part.length()>0) result.add(part.toString());
        return result;
    }
}
