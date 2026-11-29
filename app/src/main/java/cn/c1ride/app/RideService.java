package cn.c1ride.app;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import cn.c1ride.app.core.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

public final class RideService extends Service implements BleController.Listener {
    interface Listener {
        void changed(Snapshot snapshot);
        void devices(List<BleController.Candidate> devices, boolean heart, boolean scanning);
    }
    public static final class Snapshot {
        public int cadence=-1, power=-1, resistance=-1, heart=-1;
        public boolean recording, hasRide, overlay;
        public boolean voiceEnabled, voiceReady, voiceSpeaking;
        public int voiceInterval=60, voiceFields=SpeechPlan.ALL;
        public int voiceChoice=0, voiceSpeed=95;
        public long elapsedMs;
        public String bikeStatus, heartStatus, message, voiceStatus, lastSpeech, voiceName;
    }
    public final class LocalBinder extends Binder { RideService service() { return RideService.this; } }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LocalBinder binder = new LocalBinder();
    private final Set<Listener> listeners = new HashSet<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private BleController bluetooth;
    private RideOverlay overlay;
    private RideAnnouncer announcer;
    private RideJournal ride;
    private BikeProtocol.Reading bike;
    private long bikeStamp, heartStamp, nextSample, lastElapsed, lastNotification;
    private int heart=-1;
    private String bikeStatus="未连接", heartStatus="未连接", message="连接单车后，点击开始骑行。";
    private List<BleController.Candidate> candidates = new ArrayList<>();
    private boolean scanning, scanHeart, foreground, overlayRequested;
    private PowerManager.WakeLock wakeLock;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (ride != null && ride.isActive() && SystemClock.elapsedRealtime() >= nextSample) sample();
            announcer.tick(snapshot());
            publish();
            if (foreground && SystemClock.elapsedRealtime()-lastNotification > 5000) notifyState();
            handler.postDelayed(this,500);
        }
    };
    @Override public void onCreate() {
        super.onCreate();
        bluetooth = new BleController(this,this);
        overlay = new RideOverlay(this,() -> { overlayRequested=false; message="悬浮条已关闭。"; publish(); });
        announcer = new RideAnnouncer(this,this::publish,this::snapshot);
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("ride","骑行连接与记录",NotificationManager.IMPORTANCE_LOW));
        wakeLock = getSystemService(PowerManager.class).newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,"C1Ride:Recording");
        handler.post(tick);
    }
    @Override public IBinder onBind(Intent intent) { return binder; }
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null) return START_NOT_STICKY;
        String action=intent.getAction();
        if ("EXIT".equals(action)) {
            finishRide(); announcer.stop(); overlayRequested=false; overlay.hide(); bluetooth.close(); stopSelf();
            return START_NOT_STICKY;
        }
        try {
            if (!BleController.permitted(this)) {
                message="请先允许蓝牙权限"; publish(); stopSelf(); return START_NOT_STICKY;
            }
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(21,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            else startForeground(21,notification());
            foreground=true;
        } catch (RuntimeException error) {
            message="无法启动后台连接，请返回应用检查蓝牙权限"; publish(); stopSelf();
            return START_NOT_STICKY;
        }
        if ("TOGGLE".equals(action)) toggleRide();
        if ("SAVE".equals(action)) finishRide();
        return START_NOT_STICKY;
    }
    void addListener(Listener l) {
        listeners.add(l); overlay.hide(); l.changed(snapshot()); l.devices(new ArrayList<>(candidates),scanHeart,scanning);
    }
    void removeListener(Listener l) {
        listeners.remove(l);
        if (listeners.isEmpty() && overlayRequested) {
            if (overlay.show()) overlay.update(snapshot());
            else { overlayRequested=false; message="请在系统设置允许显示在其他应用上层"; }
        }
    }
    void scan(boolean heart) { bluetooth.scan(heart); }
    void stopScan() { bluetooth.stopScan(); }
    File activeFile() { return ride==null ? null : ride.file; }
    void connect(BleController.Candidate candidate, boolean heart) { bluetooth.connect(candidate,heart); }
    void prepareVoice() { announcer.prepare(); }
    void reloadVoice() { announcer.reload(); }
    void speakNow() { announcer.speakNow(); }
    void previewVoice() { announcer.preview(); }
    void configureSound(int choice,int speed) { announcer.configureSound(choice,speed); }
    void stopVoice() { announcer.stop(); }
    void configureVoice(boolean enabled,int interval,int fields) {
        announcer.configure(enabled,interval,fields,snapshot().elapsedMs);
    }
    void setOverlay(boolean visible) {
        if (visible) {
            if (!android.provider.Settings.canDrawOverlays(this)) {
                overlayRequested=false; message="请在系统设置允许显示在其他应用上层";
            } else {
                overlayRequested=true;
                if (listeners.isEmpty()) overlay.show();
                else message="悬浮条已开启，打开视频或切换应用后显示。";
            }
        } else { overlayRequested=false; overlay.hide(); message="悬浮条已关闭。"; }
        publish();
    }
    @Override public void devices(List<BleController.Candidate> devices, boolean heart, boolean scanning) {
        candidates=devices; scanHeart=heart; this.scanning=scanning;
        for (Listener l:new ArrayList<>(listeners)) l.devices(new ArrayList<>(devices),heart,scanning);
    }
    @Override public void state(boolean hr, String status) {
        if (hr) {
            heartStatus=status;
            if (!status.startsWith("已连接")) { heartStamp=0; heart=-1; }
        } else {
            bikeStatus=status;
            if (!status.startsWith("已连接")) bikeStamp=0;
        }
        publish();
    }
    @Override public void bike(BikeProtocol.Reading reading) {
        bike=reading; bikeStamp=SystemClock.elapsedRealtime(); publish();
    }
    @Override public void heart(int bpm) {
        heart=bpm; heartStamp=bpm<0 ? 0 : SystemClock.elapsedRealtime();
        heartStatus=bpm<0 ? "已连接，等待有效心率" : "已连接"; publish();
    }
    Snapshot snapshot() {
        Snapshot s=new Snapshot(); long now=SystemClock.elapsedRealtime();
        if (bike!=null && bikeStamp>0 && now-bikeStamp<=5000) {
            s.cadence=bike.cadence; s.power=bike.power; s.resistance=bike.resistance;
        }
        if (heartStamp>0 && now-heartStamp<=12000) s.heart=heart;
        s.hasRide=ride!=null; s.recording=ride!=null && ride.isActive();
        s.elapsedMs=ride==null ? lastElapsed : ride.elapsed(now);
        s.bikeStatus=bikeStatus;
        if (bikeStamp>0 && now-bikeStamp>5000) s.bikeStatus="连接中断或数据超时，等待读数";
        s.heartStatus=heartStamp>0 && now-heartStamp>12000 ? "心率数据已超时" : heartStatus;
        s.overlay=overlayRequested; s.message=message;
        if (announcer!=null) {
            s.voiceEnabled=announcer.enabled(); s.voiceReady=announcer.ready();
            s.voiceSpeaking=announcer.speaking(); s.voiceInterval=announcer.interval();
            s.voiceFields=announcer.fields(); s.voiceStatus=announcer.status(); s.lastSpeech=announcer.lastSpeech();
            s.voiceChoice=announcer.voiceChoice(); s.voiceSpeed=announcer.speedPercent(); s.voiceName=announcer.voiceName();
        }
        return s;
    }
    void toggleRide() {
        long now=SystemClock.elapsedRealtime(), wall=System.currentTimeMillis();
        try {
            if (ride==null) {
                if (snapshot().cadence<0) { message="请先连接 C1 Lite，等待读数后再开始。"; publish(); return; }
                File dir=ridesDirectory(this);
                if (!dir.exists() && !dir.mkdirs()) throw new IOException("Cannot create rides folder");
                String name="ride-"+new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.ROOT).format(new Date())
                    +"-"+UUID.randomUUID().toString().substring(0,4);
                ride=new RideJournal(new File(dir,name+".csv"),wall,now);
                lastElapsed=0; message="正在记录。可以显示悬浮条，再打开视频。";
                holdAwake(); sample();
                if (ride!=null) announcer.beginRide();
            } else if (ride.isActive()) {
                ride.pause(wall,now); releaseAwake(); message="已暂停，暂停时间不会计入骑行。";
                announcer.event("骑行已暂停。");
            } else {
                ride.resume(wall,now); holdAwake(); sample(); message="已继续记录。";
                if (ride!=null) announcer.event("继续骑行。");
            }
        } catch (IOException error) { recordingError(error); }
        publish(); if (foreground) notifyState();
    }
    private void sample() {
        if (ride==null || !ride.isActive()) return;
        long now=SystemClock.elapsedRealtime();
        Snapshot s=snapshot();
        try {
            ride.sample(System.currentTimeMillis(),now,s.cadence,s.power,s.resistance,s.heart);
            nextSample=now+1000;
        } catch (IOException error) { recordingError(error); }
    }
    private void recordingError(IOException error) {
        message="记录写入失败，已停止；已写入的数据保留在骑行记录中。";
        if (ride!=null) {
            lastElapsed=ride.elapsed(SystemClock.elapsedRealtime());
            try { ride.close(); } catch (IOException ignored) {}
            ride=null;
        }
        releaseAwake();
        announcer.event("记录写入失败，已停止骑行记录。");
    }
    void finishRide() {
        if (ride==null) return;
        RideJournal finishing=ride;
        long now=SystemClock.elapsedRealtime();
        lastElapsed=finishing.elapsed(now);
        try {
            finishing.finish(System.currentTimeMillis(),now);
            ride=null; releaseAwake(); message="CSV 已保存，正在生成 FIT。";
            announcer.event("骑行已结束，记录已保存在本机。");
            io.execute(() -> {
                try {
                    File fit=fitFor(finishing.file);
                    FitExporter.write(fit,RideJournal.read(finishing.file));
                    handler.post(() -> { message="已保存 CSV 和 FIT。可在骑行记录中导出。"; publish(); });
                } catch (IOException error) {
                    handler.post(() -> { message="CSV 已保存；FIT 生成失败，可在骑行记录中重试。"; publish(); });
                }
            });
        } catch (IOException error) { recordingError(error); }
        publish(); if (foreground) notifyState();
    }
    static File ridesDirectory(Context c) { return new File(c.getFilesDir(),"rides"); }
    static File fitFor(File csv) { return new File(csv.getParentFile(),csv.getName().replace(".csv",".fit")); }
    static String duration(long millis) {
        long seconds=Math.max(0,millis/1000);
        return String.format(Locale.ROOT,"%02d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60);
    }
    private void holdAwake() {
        if (wakeLock.isHeld()) wakeLock.release();
        wakeLock.acquire(6*60*60*1000L);
    }
    private void releaseAwake() { if (wakeLock.isHeld()) wakeLock.release(); }
    private void publish() {
        Snapshot s=snapshot(); overlay.update(s);
        for (Listener l:new ArrayList<>(listeners)) l.changed(s);
    }
    private PendingIntent command(String action,int id) {
        return PendingIntent.getService(this,id,new Intent(this,RideService.class).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notification() {
        Snapshot s=snapshot();
        Notification.Builder b=new Notification.Builder(this,"ride")
            .setSmallIcon(R.drawable.ic_c1).setContentTitle("骑伴 C1")
            .setContentText((s.recording ? "记录中  " : s.hasRide ? "已暂停  " : s.bikeStatus+"  ")
                + duration(s.elapsedMs)).setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        if (s.hasRide) {
            b.addAction(new Notification.Action.Builder(null,s.recording ? "暂停" : "继续",command("TOGGLE",1)).build());
            b.addAction(new Notification.Action.Builder(null,"结束并保存",command("SAVE",2)).build());
        } else b.addAction(new Notification.Action.Builder(null,"断开并退出",command("EXIT",3)).build());
        return b.build();
    }
    private void notifyState() {
        lastNotification=SystemClock.elapsedRealtime();
        if (Build.VERSION.SDK_INT<33
                || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED)
            getSystemService(NotificationManager.class).notify(21,notification());
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if (overlay.shown()) { overlay.hide(); overlay.show(); overlay.update(snapshot()); }
    }
    @Override public void onDestroy() {
        handler.removeCallbacks(tick); announcer.close(); finishRide(); bluetooth.close();
        overlayRequested=false; overlay.hide();
        releaseAwake(); listeners.clear(); io.shutdown(); super.onDestroy();
    }
}
