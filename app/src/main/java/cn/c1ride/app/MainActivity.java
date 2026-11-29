package cn.c1ride.app;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.view.*;
import cn.c1ride.app.core.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import static cn.c1ride.app.RideStyle.*;

public final class MainActivity extends ComponentActivity implements RideService.Listener {
    private RideService service;
    private boolean bound, wantOverlay, refreshVoice;
    private Runnable afterPermission;
    private TextView bikeState, heartState, timer, rideState, cadence, power, heart, resistance, message;
    private Button start, save, floating, voice;
    private AlertDialog voiceDialog;
    private Switch voiceSwitch;
    private Spinner voiceInterval;
    private CheckBox voiceCadence, voicePower, voiceHeart;
    private TextView voiceDetail, voiceLast;
    private Button voiceSound, voiceSpeed;
    private boolean syncingVoice;
    private AlertDialog scanDialog;
    private TextView scanMessage;
    private ArrayAdapter<String> scanAdapter;
    private List<BleController.Candidate> scanResults=new ArrayList<>();
    private boolean scanningHeart;
    private RideService.Snapshot current=new RideService.Snapshot();
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private File exportSource;
    private final ActivityResultLauncher<String[]> permissionRequest=registerForActivityResult(
        new ActivityResultContracts.RequestMultiplePermissions(),result -> {
            if (BleController.permitted(this)) {
                Runnable action=afterPermission; afterPermission=null;
                if (action!=null) action.run();
                requestNotifications();
            } else {
                afterPermission=null;
                new AlertDialog.Builder(this).setTitle("需要蓝牙权限")
                    .setMessage("连接单车和读取心率需要此权限。可在应用设置中允许后重试。")
                    .setNegativeButton("稍后",null).setPositiveButton("应用设置",(d,w) ->
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:"+getPackageName())))).show();
            }
        });
    private final ActivityResultLauncher<String> notificationRequest=registerForActivityResult(
        new ActivityResultContracts.RequestPermission(),granted -> {});
    private final ActivityResultLauncher<String[]> videoDocument=registerForActivityResult(
        new ActivityResultContracts.OpenDocument(),uri -> {
            if (uri!=null) startActivity(new Intent(this,VideoActivity.class).setData(uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        });
    private final ActivityResultLauncher<Intent> exportDocument=registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(),result -> {
            Uri uri=result.getData()==null ? null : result.getData().getData();
            if (result.getResultCode()!=RESULT_OK || uri==null || exportSource==null) return;
            File source=exportSource; exportSource=null;
            io.execute(() -> {
                try (InputStream in=new FileInputStream(source);
                     OutputStream out=getContentResolver().openOutputStream(uri,"wt")) {
                    if (out==null) throw new IOException("Cannot open destination");
                    byte[] buffer=new byte[16384]; int count;
                    while ((count=in.read(buffer))!=-1) out.write(buffer,0,count);
                    runOnUiThread(() -> toast("已导出 "+source.getName()));
                } catch (IOException | SecurityException error) {
                    runOnUiThread(() -> toast("导出失败，原始记录仍保留在应用中"));
                }
            });
        });
    private final ServiceConnection connection=new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name,IBinder binder) {
            service=((RideService.LocalBinder)binder).service(); service.addListener(MainActivity.this);
            refreshVoiceIfNeeded();
            if (voiceDialog!=null && voiceDialog.isShowing()) service.prepareVoice();
            if (wantOverlay && Settings.canDrawOverlays(MainActivity.this)) {
                wantOverlay=false; running(() -> service.setOverlay(true));
            }
        }
        @Override public void onServiceDisconnected(ComponentName name) { service=null; }
    };
    @Override public void onCreate(Bundle state) {
        super.onCreate(state); WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        if (state!=null) {
            wantOverlay=state.getBoolean("wantOverlay",false);
            refreshVoice=state.getBoolean("refreshVoice",false);
            String path=state.getString("exportSource");
            if (path!=null) {
                File f=new File(path);
                try {
                    if (f.getCanonicalPath().startsWith(RideService.ridesDirectory(this).getCanonicalPath()+File.separator))
                        exportSource=f;
                } catch (IOException ignored) {}
            }
        }
        buildUi();
    }
    @Override public void onSaveInstanceState(Bundle state) {
        state.putBoolean("wantOverlay",wantOverlay);
        state.putBoolean("refreshVoice",refreshVoice);
        if (exportSource!=null) state.putString("exportSource",exportSource.getPath());
        super.onSaveInstanceState(state);
    }
    @Override public void onStart() {
        super.onStart(); bound=bindService(new Intent(this,RideService.class),connection,BIND_AUTO_CREATE);
    }
    @Override public void onStop() {
        if (service!=null) service.removeListener(this);
        if (bound) unbindService(connection);
        bound=false; service=null; super.onStop();
    }
    @Override public void onResume() {
        super.onResume();
        refreshVoiceIfNeeded();
        if (wantOverlay && Settings.canDrawOverlays(this) && service!=null) {
            wantOverlay=false; running(() -> service.setOverlay(true));
        }
    }
    @Override public void onDestroy() {
        if (voiceDialog!=null) voiceDialog.dismiss();
        if (scanDialog!=null) scanDialog.dismiss();
        io.shutdown(); super.onDestroy();
    }
    private int dp(float n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private TextView text(String value,int size,int color) {
        TextView t=new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        t.setFontFeatureSettings("tnum"); return t;
    }
    private Button button(String value,boolean primary,Runnable action) {
        Button b=new Button(this); b.setText(value); b.setAllCaps(false); b.setTextSize(15);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},
            new int[]{MUTED,primary ? WHITE : TEAL}));
        b.setMinHeight(dp(48)); b.setMinimumWidth(0); b.setMinWidth(0);
        b.setPadding(dp(12),dp(10),dp(12),dp(10)); b.setBackgroundTintList(null);
        b.setBackground(RideStyle.interactive(this,primary ? TEAL : SOFT,12,primary));
        b.setStateListAnimator(null); b.setOnClickListener(v -> action.run()); return b;
    }
    private LinearLayout column() {
        LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private void space(LinearLayout l,int h) { l.addView(new View(this),new LinearLayout.LayoutParams(1,dp(h))); }
    private void buildUi() {
        FrameLayout outer=new FrameLayout(this); outer.setBackgroundColor(PAPER);
        ViewCompat.setOnApplyWindowInsetsListener(outer,(view,insets) -> {
            androidx.core.graphics.Insets bars=insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left,bars.top,bars.right,bars.bottom); return insets;
        });
        LinearLayout page=column(); outer.addView(page,new FrameLayout.LayoutParams(-1,-1));
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setClipToPadding(false);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        FrameLayout center=new FrameLayout(this); scroll.addView(center);
        LinearLayout body=column(); int gutter=getResources().getConfiguration().screenWidthDp>=600 ? 32 : 20;
        body.setPadding(dp(gutter),dp(16),dp(gutter),dp(8));
        center.addView(body,new FrameLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels,dp(880)),
            -2,Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        LinearLayout header=new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=text("骑伴 C1",26,INK); title.setTypeface(null,Typeface.BOLD);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(button("骑行记录",false,this::history),new LinearLayout.LayoutParams(-2,-2)); body.addView(header);
        TextView intro=text("看视频，也看得到每一次踩踏。",14,MUTED); body.addView(intro); space(body,16);

        LinearLayout clock=column(); clock.setPadding(dp(16),dp(14),dp(16),dp(12));
        clock.setBackground(RideStyle.surface(this,INK,20));
        LinearLayout clockHeader=new LinearLayout(this); clockHeader.setGravity(Gravity.CENTER_VERTICAL);
        clockHeader.addView(text("骑行用时",13,SOFT),new LinearLayout.LayoutParams(0,-2,1));
        rideState=text("准备开始",13,WHITE); clockHeader.addView(rideState); clock.addView(clockHeader);
        timer=text("00:00:00",44,WHITE); timer.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));
        timer.setGravity(Gravity.CENTER); timer.setTextDirection(View.TEXT_DIRECTION_LTR); timer.setMaxLines(1);
        timer.setAutoSizeTextTypeUniformWithConfiguration(26,44,1,TypedValue.COMPLEX_UNIT_SP);
        clock.addView(timer,new LinearLayout.LayoutParams(-1,dp(64))); body.addView(clock); space(body,12);

        LinearLayout metrics=column(); metrics.setPadding(dp(8),dp(4),dp(8),dp(4));
        metrics.setBackground(RideStyle.surface(this,WHITE,16)); body.addView(metrics);
        boolean wide=getResources().getConfiguration().screenWidthDp>=600;
        float scale=getResources().getConfiguration().fontScale;
        int columns=scale>=1.6f ? (wide ? 2 : 1) : (wide ? 4 : 2);
        String[] labels={"踏频","单车功率","心率","阻力"}, units={"rpm","W","bpm","档"};
        TextView[] values=new TextView[4]; LinearLayout row=null;
        for (int i=0;i<4;i++) {
            if (i%columns==0) {
                if (i>0) divider(metrics);
                row=new LinearLayout(this); metrics.addView(row);
            }
            values[i]=metric(row,labels[i],units[i]);
        }
        cadence=values[0]; power=values[1]; heart=values[2]; resistance=values[3]; space(body,12);

        LinearLayout devices=column(); devices.setPadding(dp(12),dp(4),dp(12),dp(4));
        devices.setBackground(RideStyle.surface(this,WHITE,16)); body.addView(devices);
        bikeState=deviceRow(devices,"Keep C1 Lite","连接单车",() -> beginScan(false));
        divider(devices); heartState=deviceRow(devices,"蓝牙心率 / GTR 4","连接心率",() -> beginScan(true));
        space(body,12);
        LinearLayout tools=new LinearLayout(this); if (scale>=1.6f && !wide) tools.setOrientation(LinearLayout.VERTICAL);
        body.addView(tools);
        floating=button("显示悬浮条",false,this::toggleOverlay);
        addPair(tools,button("打开视频",false,this::chooseVideo),floating);
        space(body,8);
        voice=button("语音播报：关闭",false,this::voiceSettings);
        voice.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        body.addView(voice,new LinearLayout.LayoutParams(-1,-2));
        message=text("连接单车后，点击开始骑行。",13,MUTED);
        message.setPadding(dp(2),dp(12),dp(2),dp(4)); body.addView(message);
        Button about=button("使用说明与开源信息",false,this::about);
        about.setBackground(RideStyle.interactive(this,PAPER,8,false)); about.setTextColor(MUTED);
        body.addView(about,new LinearLayout.LayoutParams(-1,-2));

        FrameLayout dock=new FrameLayout(this); dock.setBackgroundColor(WHITE);
        LinearLayout actions=new LinearLayout(this);
        if (scale>=1.6f && !wide) actions.setOrientation(LinearLayout.VERTICAL);
        actions.setPadding(dp(gutter),dp(12),dp(gutter),dp(12));
        dock.addView(actions,new FrameLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels,dp(880)),
            -2,Gravity.CENTER_HORIZONTAL)); page.addView(dock,new LinearLayout.LayoutParams(-1,-2));
        start=button("开始骑行",true,() -> running(() -> service.toggleRide()));
        save=button("结束并保存",false,() -> { if (service!=null) service.finishRide(); });
        start.setMinHeight(dp(52)); save.setMinHeight(dp(52)); addPair(actions,start,save);
        setContentView(outer); changed(current);
    }
    private void addPair(LinearLayout row,View first,View second) {
        boolean vertical=row.getOrientation()==LinearLayout.VERTICAL;
        row.addView(first,new LinearLayout.LayoutParams(vertical ? -1 : 0,-2,vertical ? 0 : 1));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(vertical ? -1 : 0,-2,vertical ? 0 : 1);
        if (vertical) p.topMargin=dp(8); else p.setMarginStart(dp(8)); row.addView(second,p);
    }
    private void divider(LinearLayout parent) {
        View line=new View(this); line.setBackgroundColor(SOFT);
        parent.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
    }
    private TextView deviceRow(LinearLayout parent,String name,String action,Runnable click) {
        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0,dp(6),0,dp(6));
        LinearLayout label=column(); label.setPadding(0,0,dp(8),0); label.addView(text(name,14,INK));
        TextView state=text("未连接",12,MUTED); label.addView(state);
        row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        row.addView(button(action,false,click),new LinearLayout.LayoutParams(-2,-2));
        parent.addView(row); return state;
    }
    private TextView metric(LinearLayout row,String label,String unit) {
        LinearLayout box=column(); box.setPadding(dp(8),dp(10),dp(8),dp(10)); box.setGravity(Gravity.CENTER);
        TextView name=text(label+"  "+unit,12,MUTED); name.setGravity(Gravity.CENTER); box.addView(name);
        TextView value=text("—",36,INK); value.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        value.setGravity(Gravity.CENTER); box.addView(value);
        row.addView(box,new LinearLayout.LayoutParams(0,-2,1)); return value;
    }
    @Override public void changed(RideService.Snapshot s) {
        current=s; if (timer==null) return;
        timer.setText(RideService.duration(s.elapsedMs));
        rideState.setText(s.recording ? "正在记录" : s.hasRide ? "已暂停" : s.elapsedMs>0 ? "本次记录已保存" : "准备开始");
        bikeState.setText(s.bikeStatus==null ? "未连接" : s.bikeStatus);
        heartState.setText(s.heartStatus==null ? "未连接" : s.heartStatus);
        bikeState.setTextColor(s.bikeStatus!=null && s.bikeStatus.startsWith("已连接") ? TEAL : MUTED);
        heartState.setTextColor(s.heartStatus!=null && s.heartStatus.startsWith("已连接") ? TEAL : MUTED);
        cadence.setText(number(s.cadence)); power.setText(number(s.power));
        heart.setText(number(s.heart)); resistance.setText(number(s.resistance));
        start.setText(s.recording ? "暂停骑行" : s.hasRide ? "继续骑行" : "开始骑行");
        save.setEnabled(s.hasRide); save.setAlpha(s.hasRide ? 1f : .45f);
        floating.setText(s.overlay ? "关闭悬浮条" : "显示悬浮条");
        voice.setText(getString(R.string.voice_entry,s.voiceEnabled ? "每"+intervalLabel(s.voiceInterval) : "关闭"));
        message.setText(s.message==null ? "连接单车后，点击开始骑行。" : s.message);
        updateVoiceDialog(s);
    }
    private String number(int value) { return value<0 ? "—" : Integer.toString(value); }
    private static String intervalLabel(int seconds) {
        return seconds<60 ? seconds+"秒" : seconds/60+"分钟";
    }
    private void voiceSettings() {
        if (service==null) { toast("正在准备语音，请稍候重试"); return; }
        ScrollView scroll=new ScrollView(this); LinearLayout panel=column();
        panel.setPadding(dp(24),dp(8),dp(24),dp(8)); scroll.addView(panel);
        voiceSound=button("声音：柔和女声 01 · 离线",false,this::chooseVoice);
        panel.addView(voiceSound,new LinearLayout.LayoutParams(-1,-2)); space(panel,8);
        voiceSpeed=button("语速：自然",false,this::chooseVoiceSpeed);
        panel.addView(voiceSpeed,new LinearLayout.LayoutParams(-1,-2)); space(panel,8);
        LinearLayout previewActions=new LinearLayout(this);
        if (getResources().getConfiguration().fontScale>=1.6f) previewActions.setOrientation(LinearLayout.VERTICAL);
        addPair(previewActions,button("试听声音",true,() -> { if (service!=null) service.previewVoice(); }),
            button("停止播报",false,() -> { if (service!=null) service.stopVoice(); })); panel.addView(previewActions);
        space(panel,8); voiceDetail=text("正在准备中文语音…",13,TEAL); panel.addView(voiceDetail);
        panel.addView(text("内置三种中文女声，可离线试听；声音和语速自动记住。",12,MUTED)); space(panel,12);
        voiceSwitch=new Switch(this); voiceSwitch.setText("定时语音播报"); voiceSwitch.setTextSize(16);
        voiceSwitch.setTextColor(INK); voiceSwitch.setMinHeight(dp(56)); panel.addView(voiceSwitch);
        TextView hint=text("开启后播报开始、暂停、继续和保存；骑行中按间隔播报。",13,MUTED);
        panel.addView(hint); space(panel,12);
        panel.addView(text("播报间隔",14,INK)); voiceInterval=new Spinner(this);
        ArrayAdapter<String> intervals=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,
            new String[]{"每 30 秒","每 1 分钟","每 3 分钟","每 5 分钟"});
        intervals.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        voiceInterval.setAdapter(intervals); panel.addView(voiceInterval,new LinearLayout.LayoutParams(-1,dp(52)));
        space(panel,8); panel.addView(text("播报内容",14,INK));
        voiceCadence=voiceField(panel,"踏频"); voicePower=voiceField(panel,"单车功率");
        voiceHeart=voiceField(panel,"心率");
        panel.addView(text("始终播报骑行用时；无读数的项目自动略过。暂停时不定时播报。",13,MUTED));
        space(panel,16);
        panel.addView(button("立即播报骑行数据",false,() -> { if (service!=null) service.speakNow(); }),
            new LinearLayout.LayoutParams(-1,-2));
        voiceLast=text("",12,MUTED); voiceLast.setPadding(0,dp(8),0,0); panel.addView(voiceLast);
        space(panel,12); panel.addView(button("系统语音设置",false,this::openVoiceSettings),
            new LinearLayout.LayoutParams(-1,-2));
        space(panel,8); panel.addView(text("内置女声和系统离线中文均可离线使用。播报时暂时降低视频音量，结束后恢复；外部视频应用可能自行暂停。",12,MUTED));
        voiceDialog=new AlertDialog.Builder(this).setTitle("语音播报").setView(scroll)
            .setNegativeButton("关闭",null).create();
        initializeVoiceControls(current); updateVoiceDialog(current);
        voiceSwitch.setOnCheckedChangeListener((v,checked) -> configureVoice());
        for (CheckBox field:new CheckBox[]{voiceCadence,voicePower,voiceHeart})
            field.setOnCheckedChangeListener((v,checked) -> configureVoice());
        voiceInterval.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent,View view,int position,long id) { configureVoice(); }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        voiceDialog.setOnDismissListener(d -> {
            voiceDialog=null; voiceSwitch=null; voiceInterval=null; voiceCadence=null;
            voicePower=null; voiceHeart=null; voiceDetail=null; voiceLast=null;
            voiceSound=null; voiceSpeed=null;
        });
        voiceDialog.show(); service.prepareVoice();
    }
    private CheckBox voiceField(LinearLayout panel,String label) {
        CheckBox field=new CheckBox(this); field.setText(label); field.setTextSize(15); field.setTextColor(INK);
        field.setMinHeight(dp(48)); panel.addView(field); return field;
    }
    private void configureVoice() {
        if (syncingVoice || service==null || voiceSwitch==null) return;
        int[] intervals={30,60,180,300}; int position=voiceInterval.getSelectedItemPosition();
        if (position<0 || position>=intervals.length) return;
        int fields=(voiceCadence.isChecked() ? SpeechPlan.CADENCE : 0)
            |(voicePower.isChecked() ? SpeechPlan.POWER : 0)|(voiceHeart.isChecked() ? SpeechPlan.HEART : 0);
        if (current.voiceEnabled!=voiceSwitch.isChecked() || current.voiceInterval!=intervals[position]
                || current.voiceFields!=fields)
            service.configureVoice(voiceSwitch.isChecked(),intervals[position],fields);
    }
    /** Initialize once: a live sensor tick must not undo a pending Spinner selection callback. */
    private void initializeVoiceControls(RideService.Snapshot s) {
        if (voiceSwitch==null) return;
        syncingVoice=true;
        voiceSwitch.setChecked(s.voiceEnabled);
        int position=s.voiceInterval==30 ? 0 : s.voiceInterval==180 ? 2 : s.voiceInterval==300 ? 3 : 1;
        if (voiceInterval.getSelectedItemPosition()!=position) voiceInterval.setSelection(position);
        voiceCadence.setChecked((s.voiceFields&SpeechPlan.CADENCE)!=0);
        voicePower.setChecked((s.voiceFields&SpeechPlan.POWER)!=0);
        voiceHeart.setChecked((s.voiceFields&SpeechPlan.HEART)!=0);
        syncingVoice=false;
    }
    private void updateVoiceDialog(RideService.Snapshot s) {
        if (voiceSwitch==null) return;
        voiceSound.setText("声音："+(s.voiceName==null ? RideAnnouncer.VOICE_NAMES[0] : s.voiceName));
        voiceSpeed.setText("语速："+voiceSpeedName(s.voiceSpeed));
        voiceDetail.setText(s.voiceStatus==null ? "正在准备中文语音…" : s.voiceStatus);
        voiceLast.setText(s.lastSpeech==null || s.lastSpeech.isEmpty() ? "" : "最近播报："+s.lastSpeech);
        voiceLast.setVisibility(voiceLast.length()==0 ? View.GONE : View.VISIBLE);
    }
    private String voiceSpeedName(int speed) { return speed==85 ? "舒缓" : speed==105 ? "轻快" : "自然"; }
    private void chooseVoice() {
        if (service==null) return;
        new AlertDialog.Builder(this).setTitle("选择声音")
            .setSingleChoiceItems(RideAnnouncer.VOICE_NAMES,service.snapshot().voiceChoice,(dialog,which) -> {
                if (service!=null) service.configureSound(which,service.snapshot().voiceSpeed);
                dialog.dismiss();
            }).setNegativeButton("取消",null).show();
    }
    private void chooseVoiceSpeed() {
        if (service==null) return;
        int speed=service.snapshot().voiceSpeed;
        new AlertDialog.Builder(this).setTitle("选择语速")
            .setSingleChoiceItems(new String[]{"舒缓","自然","轻快"},speed==85 ? 0 : speed==105 ? 2 : 1,(dialog,which) -> {
                if (service!=null) service.configureSound(service.snapshot().voiceChoice,new int[]{85,95,105}[which]);
                dialog.dismiss();
            }).setNegativeButton("取消",null).show();
    }
    private void openVoiceSettings() {
        Intent intent=new Intent("com.android.settings.TTS_SETTINGS");
        if (intent.resolveActivity(getPackageManager())==null) intent=new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        try { startActivity(intent); refreshVoice=true; }
        catch (ActivityNotFoundException error) { toast("请在系统设置中搜索“文字转语音”"); }
    }
    private void refreshVoiceIfNeeded() {
        if (refreshVoice && service!=null) { refreshVoice=false; service.reloadVoice(); }
    }
    private void running(Runnable action) {
        if (service==null) { toast("正在准备连接，请稍候重试"); return; }
        ensureBluetooth(() -> {
            try {
                ContextCompat.startForegroundService(this,new Intent(this,RideService.class).setAction("KEEP_ALIVE"));
                action.run();
            } catch (RuntimeException error) { toast("无法启动连接，请检查蓝牙权限"); }
        });
    }
    private void ensureBluetooth(Runnable action) {
        if (BleController.permitted(this)) { action.run(); requestNotifications(); return; }
        afterPermission=action;
        String[] permissions=Build.VERSION.SDK_INT>=31
            ? new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT}
            : new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION};
        boolean rationale=false;
        for (String permission:permissions) rationale|=shouldShowRequestPermissionRationale(permission);
        if (rationale) new AlertDialog.Builder(this).setTitle("连接蓝牙设备")
            .setMessage(Build.VERSION.SDK_INT>=31 ? "用于连接 C1 Lite 和读取蓝牙心率。"
                : "Android 8–11 将蓝牙扫描归入位置权限。本应用不获取位置，也不记录路线。")
            .setNegativeButton("取消",(d,w) -> afterPermission=null)
            .setPositiveButton("继续",(d,w) -> permissionRequest.launch(permissions)).show();
        else permissionRequest.launch(permissions);
    }
    private void requestNotifications() {
        if (Build.VERSION.SDK_INT>=33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
                && !getPreferences(0).getBoolean("notificationsAsked",false)) {
            getPreferences(0).edit().putBoolean("notificationsAsked",true).apply();
            notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }
    private void beginScan(boolean hr) {
        running(() -> {
            scanningHeart=hr; scanResults=new ArrayList<>();
            LinearLayout panel=column(); panel.setPadding(dp(20),dp(8),dp(20),dp(8));
            scanMessage=text(hr ? "寻找心率设备。GTR 4 需先开启可用的心率广播。" : "请给单车通电，并退出 Keep 和 QZ。",14,MUTED);
            panel.addView(scanMessage);
            ListView list=new ListView(this); scanAdapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<>());
            list.setAdapter(scanAdapter); panel.addView(list,new LinearLayout.LayoutParams(-1,dp(210)));
            scanDialog=new AlertDialog.Builder(this).setTitle(hr ? "选择心率设备" : "选择 C1 Lite")
                .setView(panel).setNegativeButton("取消",null).create();
            scanDialog.setOnDismissListener(d -> { if (service!=null) service.stopScan(); });
            list.setOnItemClickListener((p,v,position,id) -> {
                if (position>=scanResults.size() || service==null) return;
                BleController.Candidate candidate=scanResults.get(position);
                scanDialog.dismiss(); service.connect(candidate,scanningHeart);
            });
            scanDialog.show(); service.scan(hr);
        });
    }
    @Override public void devices(List<BleController.Candidate> found,boolean hr,boolean scanning) {
        if (scanDialog==null || !scanDialog.isShowing() || hr!=scanningHeart) return;
        scanResults=new ArrayList<>(found); scanAdapter.clear();
        for (BleController.Candidate c:found) scanAdapter.add(c.toString());
        scanAdapter.notifyDataSetChanged();
        scanMessage.setText(scanning ? "正在扫描，点击设备连接。"
            : found.isEmpty() ? hr ? "未找到。请确认手表有电，并已开启心率广播；普通蓝牙配对不等于心率广播。"
                : "未找到 C1 Lite。请确认已通电、靠近，并退出 Keep 和 QZ。"
            : "扫描结束，点击设备连接。");
    }
    private void toggleOverlay() {
        if (service!=null && current.overlay) { service.setOverlay(false); return; }
        if (!Settings.canDrawOverlays(this)) {
            wantOverlay=true;
            new AlertDialog.Builder(this).setTitle("显示骑行悬浮条")
                .setMessage("请在下一页允许显示在其他应用上层。悬浮条可拖动，点击可返回骑行。")
                .setNegativeButton("稍后",(d,w) -> wantOverlay=false)
                .setPositiveButton("前往设置",(d,w) -> {
                    try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()))); }
                    catch (ActivityNotFoundException error) { toast("请在系统应用权限中允许悬浮窗"); }
                }).show();
        } else running(() -> service.setOverlay(true));
    }
    private void chooseVideo() {
        List<String> labels=new ArrayList<>(); List<Intent> intents=new ArrayList<>();
        labels.add("选择本地视频"); intents.add(null);
        Intent browser=Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_BROWSER);
        if (browser.resolveActivity(getPackageManager())!=null) { labels.add("打开浏览器"); intents.add(browser); }
        Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Set<String> added=new HashSet<>();
        for (ResolveInfo info:getPackageManager().queryIntentActivities(launcher,0)) {
            String pkg=info.activityInfo.packageName;
            if (!(pkg.contains("qiyi") || pkg.contains("youku") || pkg.contains("bilibili")
                    || pkg.contains("tencent.qqlive") || pkg.contains("mgtv") || pkg.contains("vlc")
                    || pkg.contains("mxtech.videoplayer"))) continue;
            if (!added.add(pkg)) continue;
            labels.add(info.loadLabel(getPackageManager()).toString());
            intents.add(new Intent().setComponent(new ComponentName(pkg,info.activityInfo.name)));
        }
        new AlertDialog.Builder(this).setTitle("打开视频")
            .setItems(labels.toArray(new String[0]),(d,which) -> {
                if (intents.get(which)==null) videoDocument.launch(new String[]{"video/*"});
                else try { startActivity(intents.get(which)); }
                    catch (ActivityNotFoundException error) { toast("未找到可用的视频应用"); }
            }).show();
    }
    private void history() {
        File active=service==null ? null : service.activeFile();
        io.execute(() -> {
            File[] files=RideService.ridesDirectory(this).listFiles((dir,name) -> name.endsWith(".csv"));
            List<File> rides=new ArrayList<>(); List<String> labels=new ArrayList<>();
            if (files!=null) {
                Arrays.sort(files,(a,b) -> b.getName().compareTo(a.getName()));
                for (File f:files) {
                    if (f.equals(active)) continue;
                    try {
                        List<RidePoint> rows=RideJournal.read(f); RidePoint first=rows.get(0), last=rows.get(rows.size()-1);
                        labels.add(new SimpleDateFormat("MM月dd日 HH:mm",Locale.CHINA).format(new Date(first.timestampMs))
                            +"   "+RideService.duration(last.elapsedMs)
                            +("stop".equals(last.kind) ? "" : "  中断记录"));
                        rides.add(f);
                    } catch (IOException ignored) {}
                }
            }
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (rides.isEmpty()) { toast("暂无已保存的骑行。结束骑行后会自动保存。"); return; }
                new AlertDialog.Builder(this).setTitle("骑行记录")
                    .setItems(labels.toArray(new String[0]),(d,which) -> exportOptions(rides.get(which)))
                    .setNegativeButton("关闭",null).show();
            });
        });
    }
    private void exportOptions(File csv) {
        new AlertDialog.Builder(this).setTitle("导出骑行记录")
            .setItems(new String[]{"导出 FIT 运动记录","导出 CSV 原始数据"},(d,which) -> {
                io.execute(() -> {
                    try {
                        File selected=csv;
                        if (which==0) {
                            selected=RideService.fitFor(csv);
                            if (!selected.exists()) FitExporter.write(selected,RideJournal.read(csv));
                        }
                        File file=selected;
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            exportSource=file;
                            exportDocument.launch(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE)
                                .setType(which==0 ? "application/octet-stream" : "text/csv")
                                .putExtra(Intent.EXTRA_TITLE,file.getName()));
                        });
                    } catch (IOException error) { runOnUiThread(() -> toast("记录读取失败，原文件仍保留")); }
                });
            }).setNegativeButton("取消",null).show();
    }
    private void about() {
        new AlertDialog.Builder(this).setTitle("骑伴 C1 · "+BuildConfig.VERSION_NAME)
            .setMessage("为 Keep C1 Lite 制作的独立开源应用。\n\n"
                +"连接单车 → 开始骑行 → 显示悬浮条 → 打开视频 → 结束并保存。\n\n"
                +"语音播报默认关闭；内置三种离线中文女声，支持试听、语速和播报内容设置，也可选系统离线中文。\n\n"
                +"记录只保存在本机，不需要账号。功率为单车上报值，未做仪器校准。首版不估算速度和距离。\n\n"
                +"心率接口接收标准蓝牙心率。GTR 4 是否能广播，需充电后实测。\n\n"
                +"C1 Lite 协议参考 GPLv3 项目 qdomyos-zwift，本项目同样采用 GPLv3。")
            .setPositiveButton("知道了",null)
            .setNeutralButton("QZ 上游源码",(d,w) ->
                startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/cagnulein/qdomyos-zwift"))))
            .setNegativeButton("断开并退出",(d,w) -> {
                if (service!=null) service.finishRide();
                stopService(new Intent(this,RideService.class)); finish();
            }).show();
    }
    private void toast(String value) { Toast.makeText(this,value,Toast.LENGTH_LONG).show(); }
}
