package cn.c1ride.app.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Versioned local ZIP of original CSV journals. No preferences, identities or voice files. */
public final class RideBackup {
    private static final String HEADER="C1RIDE_BACKUP\t1";
    private static final long FILE_LIMIT=16L*1024*1024, TOTAL_LIMIT=256L*1024*1024;
    private static final int COUNT_LIMIT=2000;
    private RideBackup() {}
    private static boolean safeName(String name) {
        return name.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,119}\\.csv");
    }
    private static void validate(File file) throws IOException {
        if (file.length()>FILE_LIMIT) throw new IOException("单条记录超过 16 MB");
        List<RidePoint> rows=RideJournal.read(file);
        if (!"start".equals(rows.get(0).kind) || rows.get(0).elapsedMs!=0)
            throw new IOException("记录缺少开始事件");
        long elapsed=-1; boolean active=false, stopped=false;
        for (int i=0;i<rows.size();i++) {
            RidePoint p=rows.get(i);
            if (stopped || p.elapsedMs<elapsed) throw new IOException("记录时间或事件顺序无效");
            if ("start".equals(p.kind)) { if (i!=0) throw new IOException("重复开始事件"); active=true; }
            else if ("sample".equals(p.kind)) { if (!active) throw new IOException("暂停期间含采样"); }
            else if ("pause".equals(p.kind)) { if (!active) throw new IOException("重复暂停事件"); active=false; }
            else if ("resume".equals(p.kind)) { if (active || p.elapsedMs!=elapsed) throw new IOException("继续事件无效"); active=true; }
            else if ("stop".equals(p.kind)) { if (!active && p.elapsedMs!=elapsed) throw new IOException("暂停后计时无效"); stopped=true; }
            elapsed=p.elapsedMs;
        }
    }
    public static String sha256(File file) throws IOException {
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            try (InputStream in=new BufferedInputStream(new FileInputStream(file))) {
                byte[] buffer=new byte[16384]; int n;
                while ((n=in.read(buffer))!=-1) digest.update(buffer,0,n);
            }
            StringBuilder result=new StringBuilder();
            for (byte b:digest.digest()) result.append(String.format(Locale.ROOT,"%02x",b&255));
            return result.toString();
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    /** Caller excludes an active journal. All records are checked before any archive is written. */
    public static int write(OutputStream destination,List<File> records) throws IOException {
        if (records.size()>COUNT_LIMIT) throw new IOException("一次最多备份 2000 条记录");
        StringBuilder manifest=new StringBuilder(HEADER+"\n");
        Set<String> names=new HashSet<>(); long total=0;
        for (File file:records) {
            if (!safeName(file.getName()) || !names.add(file.getName())) throw new IOException("记录文件名无效或重复");
            validate(file); total+=file.length();
            if (total>TOTAL_LIMIT) throw new IOException("备份超过 256 MB，请分批处理");
            manifest.append(sha256(file)).append('\t').append(file.length()).append('\t').append(file.getName()).append('\n');
        }
        try (ZipOutputStream zip=new ZipOutputStream(destination,StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("manifest.tsv")); zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8)); zip.closeEntry();
            byte[] buffer=new byte[16384];
            for (File file:records) {
                zip.putNextEntry(new ZipEntry("rides/"+file.getName()));
                try (InputStream in=new FileInputStream(file)) { int n; while ((n=in.read(buffer))!=-1) zip.write(buffer,0,n); }
                zip.closeEntry();
            }
        }
        return records.size();
    }
    public static final class Result {
        public final int imported,duplicates,renamed;
        Result(int imported,int duplicates,int renamed) { this.imported=imported; this.duplicates=duplicates; this.renamed=renamed; }
    }
    public static final class Plan implements AutoCloseable {
        private final File directory;
        private final List<File> records;
        private boolean applied;
        Plan(File directory,List<File> records) { this.directory=directory; this.records=records; }
        public int count() { return records.size(); }
        /** No overwrite. Failed commits roll back only the newly created paths. */
        public synchronized Result restore(File destination) throws IOException {
            if (applied) throw new IOException("这个备份已恢复");
            if (!destination.isDirectory() && !destination.mkdirs()) throw new IOException("无法创建记录目录");
            Set<String> hashes=new HashSet<>();
            File[] existing=destination.listFiles((d,n) -> n.endsWith(".csv"));
            if (existing!=null) for (File f:existing) hashes.add(sha256(f));
            List<File> created=new ArrayList<>(); int duplicates=0,renamed=0;
            try {
                for (File source:records) {
                    String hash=sha256(source);
                    if (!hashes.add(hash)) { duplicates++; continue; }
                    File target=new File(destination,source.getName());
                    boolean conflict=target.exists() || fitFor(target).exists();
                    if (conflict) {
                        renamed++;
                        String stem=source.getName().substring(0,source.getName().length()-4);
                        stem=stem.substring(0,Math.min(stem.length(),96));
                        int suffix=1;
                        do { target=new File(destination,stem+"-import-"+(suffix++)+".csv"); }
                        while (target.exists() || fitFor(target).exists());
                    }
                    // This intentionally has no REPLACE_EXISTING; concurrent changes cannot overwrite history.
                    Files.move(source.toPath(),target.toPath()); created.add(target);
                }
                applied=true; return new Result(created.size(),duplicates,renamed);
            } catch (IOException error) {
                for (File file:created) if (!file.delete()) error.addSuppressed(new IOException("无法回滚新文件 "+file.getName()));
                throw error;
            }
        }
        @Override public void close() { removeStage(directory); }
    }
    private static File fitFor(File csv) { return new File(csv.getParentFile(),csv.getName().replaceFirst("\\.csv$",".fit")); }
    private static void removeStage(File directory) {
        File[] files=directory.listFiles();
        if (files!=null) for (File file:files) file.delete(); // flat, privately created staging directory only
        directory.delete();
    }
    /** Fully validate in private staging before asking the UI to merge with existing records. */
    public static Plan stage(InputStream source,File cache) throws IOException {
        if (!cache.isDirectory() && !cache.mkdirs()) throw new IOException("无法创建临时目录");
        File stage=Files.createTempDirectory(cache.toPath(),"ride-import-").toFile();
        boolean success=false;
        try {
            Set<String> seen=new HashSet<>(); List<File> records=new ArrayList<>();
            long total=0;
            try (ZipInputStream zip=new ZipInputStream(source,StandardCharsets.UTF_8)) {
                ZipEntry entry; byte[] buffer=new byte[16384];
                while ((entry=zip.getNextEntry())!=null) {
                    String name=entry.getName();
                    boolean manifest="manifest.tsv".equals(name);
                    if (!seen.add(name) || seen.size()>COUNT_LIMIT+1 || entry.isDirectory()
                            || (!manifest && (!name.startsWith("rides/") || !safeName(name.substring(6)))))
                        throw new IOException("备份含无效路径、重复或过多文件");
                    File output=new File(stage,manifest ? "manifest.tsv" : name.substring(6));
                    long size=0;
                    try (OutputStream out=new BufferedOutputStream(new FileOutputStream(output))) {
                        int n;
                        while ((n=zip.read(buffer))!=-1) {
                            size+=n; total+=n;
                            if (size>(manifest ? 1024*1024 : FILE_LIMIT) || total>TOTAL_LIMIT+1024*1024)
                                throw new IOException("备份解压大小超过限制");
                            out.write(buffer,0,n);
                        }
                    }
                    if (!manifest) records.add(output);
                    zip.closeEntry();
                }
            }
            File manifest=new File(stage,"manifest.tsv");
            Set<String> listed=new HashSet<>();
            try (BufferedReader in=new BufferedReader(new InputStreamReader(new FileInputStream(manifest),StandardCharsets.UTF_8))) {
                if (!HEADER.equals(in.readLine())) throw new IOException("不是受支持的骑伴备份");
                String line;
                while ((line=in.readLine())!=null) {
                    String[] fields=line.split("\t",-1);
                    if (fields.length!=3 || !fields[0].matches("[0-9a-f]{64}") || !safeName(fields[2]) || !listed.add(fields[2]))
                        throw new IOException("备份校验清单无效");
                    File file=new File(stage,fields[2]); long size;
                    try { size=Long.parseLong(fields[1]); } catch (NumberFormatException e) { throw new IOException("文件长度无效",e); }
                    if (!file.isFile() || size<0 || file.length()!=size || !fields[0].equals(sha256(file)))
                        throw new IOException("备份文件校验失败");
                    validate(file);
                }
            }
            if (listed.size()!=records.size()) throw new IOException("备份清单与文件不匹配");
            for (File f:records) if (!listed.contains(f.getName())) throw new IOException("记录未列入校验清单");
            success=true; return new Plan(stage,records);
        } finally { if (!success) removeStage(stage); }
    }
}
