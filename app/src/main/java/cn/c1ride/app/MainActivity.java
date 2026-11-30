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


import java.util.*;

import static cn.c1ride.app.RideStyle.*;

public final class MainActivity extends ComponentActivity implements RideService.Listener {
    private RideService service;
    private boolean bound, wantOverlay, refreshVoice;
    private Runnable afterPermission;
    private TextView bikeState, heartState, timer, rideState, power, heart, resistance, message, targetState;
    private RideShell shell;
    private CadenceGauge gauge;
    private ProgressBar targetProgress;
    private Button headerState;
    private int currentPage;
    private final int[] scrollPositions=new int[4];
    private Button start, save, floating, voice;
    private AlertDialog voiceDialog;
    private Switch voiceSwitch;
    private Spinner voiceInterval;
    private CheckBox voiceCadence, voicePower, voiceHeart, voiceConcise;
    private TextView voiceDetail, voiceLast;
    private Button voiceSound, voiceSpeed;
    private boolean syncingVoice;
    private AlertDialog scanDialog;
    private TextView scanMessage;
    private LinearLayout scanDeviceRows;
    private CheckBox scanAllDevices;
    private final List<String> scanLabels=new ArrayList<>();
    private List<BleController.Candidate> scanResults=new ArrayList<>();
    private boolean scanningHeart, scanQuick;
    private RideService.Snapshot current=new RideService.Snapshot();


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
            if (uri!=null) {
                try {
                    getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    getPreferences(0).edit().putString("lastVideo",uri.toString()).apply();
                } catch (SecurityException ignored) {}
                openLocalVideo(uri);
            }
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
        }
        currentPage=state==null ? getIntent().getIntExtra("page",0) : state.getInt("page",0);
        if (currentPage!=1 && currentPage!=3) currentPage=0;
        if (state!=null) { int[] positions=state.getIntArray("scroll"); if (positions!=null) System.arraycopy(positions,0,scrollPositions,0,Math.min(4,positions.length)); }
        buildUi();
        shell.scroll.post(() -> shell.scroll.scrollTo(0,scrollPositions[currentPage]));
    }
    @Override public void onSaveInstanceState(Bundle state) {
        state.putBoolean("wantOverlay",wantOverlay);
        state.putBoolean("refreshVoice",refreshVoice);

        if (shell!=null) scrollPositions[currentPage]=shell.scroll.getScrollY();
        state.putInt("page",currentPage); state.putIntArray("scroll",scrollPositions);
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
        super.onDestroy();
    }
    private int dp(float n) { return RideStyle.dp(this,n); }
    private TextView text(String words,int size,int color) { return RideUi.text(this,words,size,color); }
    private Button button(String words,boolean primary,Runnable action) { return RideUi.button(this,words,primary,action); }
    private LinearLayout column() { return RideUi.column(this); }
    private void space(LinearLayout l,int height) { RideUi.space(l,height); }
    private void addPair(LinearLayout row,View first,View second) { RideUi.pair(row,first,second); }
    private void divider(LinearLayout parent) { RideUi.line(parent); }
    private void goPage(int page) {
        if (page==2) { history(); return; }
        if (page==currentPage && shell!=null) return;
        if (shell!=null) scrollPositions[currentPage]=shell.scroll.getScrollY();
        currentPage=page; buildUi();
        shell.scroll.post(() -> shell.scroll.scrollTo(0,scrollPositions[currentPage]));
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent); setIntent(intent);
        int page=intent.getIntExtra("page",0); goPage(page==1 || page==3 ? page : 0);
    }
    private void buildUi() {
        timer=null; rideState=null; bikeState=null; heartState=null; power=null; heart=null; resistance=null;
        message=null; targetState=null; gauge=null; targetProgress=null; start=null; save=null; floating=null; voice=null;
        String[] titles={"骑行座舱","边看，边骑。","骑行记录","偏好与设备"};
        String[] hints={"把握自己的节奏","打开喜欢的视频，数据随行","只保存在这台设备","让陪伴刚刚好"};
        shell=new RideShell(this,currentPage,titles[currentPage],hints[currentPage],this::goPage);
        if (getResources().getConfiguration().fontScale<1.6f) {
            headerState=button("连接单车",false,() -> beginScan(false));
            headerState.setTextSize(12); shell.header.addView(headerState,new LinearLayout.LayoutParams(-2,-2));
        } else headerState=null;
        if (currentPage==0) buildRide(); else if (currentPage==1) buildVideo(); else buildSettings();
        changed(current);
    }
    private void buildRide() {
        boolean split=shell.wide && getResources().getConfiguration().fontScale<1.6f;
        LinearLayout columns=new LinearLayout(this); if (!split) columns.setOrientation(LinearLayout.VERTICAL);
        shell.body.addView(columns);
        LinearLayout cockpit=RideUi.card(this); cockpit.setBackground(RideStyle.cockpit(this));
        columns.addView(cockpit,new LinearLayout.LayoutParams(split ? 0 : -1,-2,split ? 1.25f : 0));
        rideState=text("准备开骑",12,TEAL); cockpit.addView(rideState);
        gauge=new CadenceGauge(this); cockpit.addView(gauge,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout metrics=new LinearLayout(this);
        if (getResources().getConfiguration().fontScale>=1.6f) metrics.setOrientation(LinearLayout.VERTICAL);
        power=metric(metrics,"单车功率 · W","单车上报值",SILVER);
        resistance=metric(metrics,"阻力 · 档","仅显示",INK);
        heart=metric(metrics,"心率 · bpm","可选蓝牙心率",ROSE); cockpit.addView(metrics);
        space(cockpit,18); divider(cockpit); space(cockpit,16);
        cockpit.addView(text("有效骑行用时",12,MUTED));
        timer=text("00:00:00",36,INK); timer.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
        timer.setTextDirection(View.TEXT_DIRECTION_LTR); timer.setMaxLines(1);
        timer.setAutoSizeTextTypeUniformWithConfiguration(24,36,1,TypedValue.COMPLEX_UNIT_SP);
        cockpit.addView(timer,new LinearLayout.LayoutParams(-1,dp(getResources().getConfiguration().fontScale>=1.6f ? 86 : 54)));
        cockpit.addView(text("停踩继续计时 · 休息时可暂停",12,MUTED));
        space(cockpit,18);
        targetProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        targetProgress.setMax(1000); targetProgress.setProgressTintList(ColorStateList.valueOf(SILVER));
        targetProgress.setProgressBackgroundTintList(ColorStateList.valueOf(LINE));
        targetProgress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cockpit.addView(targetProgress,new LinearLayout.LayoutParams(-1,dp(6)));
        targetState=text("未设时长目标",12,MUTED); targetState.setPadding(0,dp(8),0,0); cockpit.addView(targetState);

        LinearLayout aside=column(); LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(split ? 0 : -1,-2,split ? 1 : 0);
        if (split) ap.setMarginStart(dp(24)); else ap.topMargin=dp(20); columns.addView(aside,ap);
        aside.addView(videoEntry()); space(aside,20);
        aside.addView(RideUi.heading(this,"设备连接",14)); space(aside,6);
        bikeState=deviceRow(aside,RideIcon.BIKE,"Keep C1 Lite","踏频、单车功率与阻力",() -> beginScan(false));
        divider(aside);
        heartState=deviceRow(aside,RideIcon.HEART,"蓝牙心率","可选设备 · GTR 4 待实测",() -> beginScan(true)); divider(aside);
        space(aside,18);
        voice=button("语音陪伴 · 关闭",false,this::voiceSettings); voice.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        voice.setCompoundDrawablesWithIntrinsicBounds(new RideIcon(this,RideIcon.VOICE,TEAL),null,null,null);
        voice.setCompoundDrawablePadding(dp(12)); aside.addView(voice,new LinearLayout.LayoutParams(-1,-2)); space(aside,10);
        LinearLayout options=RideUi.actions(this);
        addPair(options,button("目标与间歇",false,() -> settings(2)),button("悬浮条设置",false,() -> settings(1))); aside.addView(options);
        space(aside,10); floating=button("显示悬浮条",false,this::toggleOverlay); aside.addView(floating,new LinearLayout.LayoutParams(-1,-2));
        message=text("连接单车后，点击一键开骑。",12,MUTED); message.setPadding(0,dp(14),0,0); aside.addView(message);
        addRideDock();
    }
    private TextView metric(LinearLayout row,String label,String note,int color) {
        LinearLayout box=column(); box.setPadding(dp(4),dp(10),dp(4),dp(10));
        box.addView(text(label,12,MUTED)); TextView value=text("—",32,color);
        value.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD)); box.addView(value);
        box.addView(text(note,11,MUTED));
        boolean vertical=row.getOrientation()==LinearLayout.VERTICAL;
        row.addView(box,new LinearLayout.LayoutParams(vertical ? -1 : 0,-2,vertical ? 0 : 1)); return value;
    }
    private TextView deviceRow(LinearLayout parent,int icon,String title,String note,Runnable click) {
        LinearLayout row=RideUi.entry(this,icon,title,note,click); parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
        TextView state=text("未连接",12,MUTED); state.setPadding(dp(52),0,dp(12),dp(12)); parent.addView(state); return state;
    }
    private View videoEntry() {
        FrameLayout frame=new FrameLayout(this); frame.setBackground(RideStyle.outlined(this,WHITE,14)); frame.setClipToOutline(true);
        int height=getResources().getConfiguration().fontScale>=1.6f ? 260 : currentPage==1 && shell.wide ? 320 : 190;
        frame.setLayoutParams(new LinearLayout.LayoutParams(-1,dp(height)));
        frame.addView(new VideoBackdrop(this),new FrameLayout.LayoutParams(-1,-1));
        LinearLayout label=column(); label.setPadding(dp(18),dp(100),dp(18),dp(18));
        TextView title=RideUi.heading(this,"边看，边骑。",23); label.addView(title);
        label.addView(text("选择本地视频或已安装的视频应用  ›",12,INK)); frame.addView(label,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        frame.setMinimumHeight(dp(190)); frame.setFocusable(true); frame.setContentDescription("打开视频，选择本地视频或视频应用");
        frame.setForeground(RideStyle.interactive(this,android.graphics.Color.TRANSPARENT,14,true));
        frame.setOnClickListener(v -> chooseVideo()); return frame;
    }
    private void addRideDock() {
        LinearLayout dock=column(); dock.setPadding(dp(20),dp(12),dp(20),dp(12)); dock.setBackgroundColor(WHITE);
        LinearLayout actions=RideUi.actions(this);
        start=button("一键开骑",true,this::startRide); save=button("结束并保存",false,this::confirmFinish);
        addPair(actions,start,save); dock.addView(actions); shell.dock(dock);
    }
    private void confirmFinish() {
        if (service==null || !current.hasRide) return;
        new AlertDialog.Builder(this).setTitle("结束本次骑行？")
            .setMessage("记录将保存在本机，可在骑行记录中查看曲线并导出 CSV / FIT。")
            .setNegativeButton("继续骑行",null).setPositiveButton("结束并保存",(d,w) -> {
                if (service==null || !current.hasRide) return;
                java.io.File file=service.activeFile(); service.finishRide();
                if (file!=null && service.snapshot().message.startsWith("CSV 已保存")) {
                    new AlertDialog.Builder(this).setTitle("本次记录已保存")
                        .setMessage("CSV 已保存，FIT 正在后台生成。")
                        .setNegativeButton("留在座舱",null).setPositiveButton("查看记录",(a,b) ->
                            startActivity(new Intent(this,HistoryActivity.class).putExtra("record",file.getName()))).show();
                }
            }).show();
    }
    private void buildVideo() {
        shell.body.addView(videoEntry()); space(shell.body,18);
        LinearLayout controls=RideUi.card(this); controls.addView(RideUi.heading(this,"视频里的骑行搭档",18)); space(controls,8);
        controls.addView(text("本地视频全屏播放；悬浮条在切到视频后显示。",13,MUTED)); space(controls,14);
        LinearLayout actions=RideUi.actions(this); floating=button("显示悬浮条",true,this::toggleOverlay);
        addPair(actions,floating,button("选择视频",false,this::chooseVideo)); controls.addView(actions); space(controls,10);
        controls.addView(RideUi.entry(this,RideIcon.OVERLAY,"自定义悬浮条","指标、透明度与位置锁定",() -> settings(1)));
        divider(controls); voice=button("语音陪伴 · 关闭",false,this::voiceSettings); controls.addView(voice,new LinearLayout.LayoutParams(-1,-2));
        shell.body.addView(controls); space(shell.body,18);
        LinearLayout tips=column(); tips.addView(RideUi.heading(this,"保持画面，也保持记录",16)); space(tips,10);
        tips.addView(text("先一键开骑，再打开视频。暂停排除有效用时，停踩仍计时。\n\n点按悬浮条可返回座舱；× 只隐藏悬浮条，不结束骑行。第三方视频应用的悬浮与声音配合仍需实测。",13,MUTED)); shell.body.addView(tips);
        message=text("",12,MUTED); message.setPadding(0,dp(18),0,0); shell.body.addView(message); addRideDock();
    }
    private void buildSettings() {
        LinearLayout devices=RideUi.card(this); devices.addView(RideUi.heading(this,"我的设备",18)); space(devices,10);
        bikeState=deviceRow(devices,RideIcon.BIKE,"Keep C1 Lite","已选择的单车会自动记住",() -> beginScan(false)); divider(devices);
        heartState=deviceRow(devices,RideIcon.HEART,"蓝牙心率","GTR 4 广播能力待实测",() -> beginScan(true));
        shell.body.addView(devices); space(shell.body,18);
        LinearLayout preferences=RideUi.card(this); preferences.addView(RideUi.heading(this,"骑行偏好",18)); space(preferences,10);
        preferences.addView(RideUi.entry(this,RideIcon.RIDE,"一键开骑","记住单车，设置开始后的悬浮条",() -> settings(0))); divider(preferences);
        preferences.addView(RideUi.entry(this,RideIcon.OVERLAY,"悬浮条外观与位置","选择读数、背景透明度和锁定",() -> settings(1))); divider(preferences);
        preferences.addView(RideUi.entry(this,RideIcon.TARGET,"时长目标与间歇提醒","按有效骑行用时提醒，不调整阻力",() -> settings(2))); divider(preferences);
        voice=button("语音陪伴 · 关闭",false,this::voiceSettings); preferences.addView(voice,new LinearLayout.LayoutParams(-1,-2));
        shell.body.addView(preferences); space(shell.body,18);
        LinearLayout local=RideUi.card(this); local.addView(RideUi.heading(this,"记录与应用",18)); space(local,10);
        local.addView(RideUi.entry(this,RideIcon.HISTORY,"骑行记录与备份","真实曲线、导出和全部记录备份",this::history)); divider(local);
        local.addView(RideUi.entry(this,RideIcon.SETTINGS,"使用说明与开源信息","骑伴 C1 · "+BuildConfig.VERSION_NAME+" · GPL-3.0",this::about));
        shell.body.addView(local); space(shell.body,18);
        shell.body.addView(text("记录只保存在本机，无需账号。\n支持 Android 8.0 及以上，C5 与 GTR 4 兼容性待实测。",12,MUTED));
    }
    private void settings(int section) {
        if (service==null) { toast("正在准备，请稍候重试"); return; }
        RideSettings.showSection(this,service,() -> beginScan(false),section);
    }
    @Override public void changed(RideService.Snapshot s) {
        current=s; if (shell==null) return;
        if (headerState!=null) headerState.setText(s.cadence>=0 ? "C1 Lite 已连接" : s.quickStarting ? "正在连接…" : "连接单车");
        if (timer!=null) timer.setText(RideService.duration(s.elapsedMs));
        if (rideState!=null) {
            rideState.setText(s.quickStarting ? "◌  等待有效读数" : s.recording ? "●  正在记录" : s.hasRide ? "Ⅱ  已暂停" : s.elapsedMs>0 ? "○  本次记录已保存" : "○  准备开骑");
            rideState.setTextColor(s.hasRide && !s.recording ? AMBER : TEAL);
        }
        if (bikeState!=null) bikeState.setText(s.bikeStatus==null ? "未连接" : s.bikeStatus);
        if (heartState!=null) heartState.setText(s.heartStatus==null ? "未连接" : s.heartStatus);
        if (gauge!=null) gauge.update(s.cadence);
        if (power!=null) power.setText(number(s.power));
        if (heart!=null) heart.setText(number(s.heart));
        if (resistance!=null) resistance.setText(number(s.resistance));
        if (start!=null) { start.setText(s.quickStarting ? "取消开骑" : s.recording ? "暂停骑行" : s.hasRide ? "继续骑行" : "一键开骑"); start.setEnabled(!s.archiveBusy); }
        if (save!=null) { save.setEnabled(s.hasRide); save.setAlpha(s.hasRide ? 1f : .45f); }
        if (floating!=null) floating.setText(s.overlay ? "关闭悬浮条" : "显示悬浮条");
        if (voice!=null) voice.setText(getString(R.string.voice_entry,s.voiceEnabled ? "每"+intervalLabel(s.voiceInterval) : "定时播报已关闭"));
        if (targetState!=null) {
            targetState.setText(s.targetStatus==null || s.targetStatus.isEmpty() ? "未设时长目标" : s.targetStatus);
            int minutes=service==null ? getSharedPreferences("ride",0).getInt("goalMinutes",0) : service.targetConfig().goalMinutes;
            targetProgress.setVisibility(minutes>0 ? View.VISIBLE : View.GONE);
            targetProgress.setProgress(minutes>0 ? (int)Math.min(1000,s.elapsedMs*1000/(minutes*60000L)) : 0);
        }
        if (message!=null) message.setText(s.message==null ? "连接单车后，点击一键开骑。" : s.message);
        updateVoiceDialog(s);
    }

    private void startRide() {
        if (service==null) { toast("正在准备，请稍候重试"); return; }
        if (current.quickStarting) { service.cancelQuickRide(); return; }
        if (current.hasRide) { running(() -> service.toggleRide()); return; }
        if (service.hasRememberedBike()) running(() -> service.quickRide());
        else beginScan(false,true);
    }
    private String number(int value) { return value<0 ? "—" : Integer.toString(value); }
    private static String intervalLabel(int seconds) {
        return seconds<60 ? seconds+"秒" : seconds/60+"分钟";
    }
    private void voiceSettings() {
        if (service==null) { toast("正在准备语音，请稍候重试"); return; }
        ScrollView scroll=new ScrollView(this); LinearLayout panel=column();
        panel.setPadding(dp(24),dp(8),dp(24),dp(8)); scroll.addView(panel);
        voiceSound=button("声音：推荐中文语音",false,this::chooseVoice);
        panel.addView(voiceSound,new LinearLayout.LayoutParams(-1,-2)); space(panel,8);
        voiceSpeed=button("语速：自然",false,this::chooseVoiceSpeed);
        panel.addView(voiceSpeed,new LinearLayout.LayoutParams(-1,-2)); space(panel,8);
        LinearLayout previewActions=new LinearLayout(this);
        if (getResources().getConfiguration().fontScale>=1.6f) previewActions.setOrientation(LinearLayout.VERTICAL);
        addPair(previewActions,button("试听声音",true,() -> { if (service!=null) service.previewVoice(); }),
            button("停止播报",false,() -> { if (service!=null) service.stopVoice(); })); panel.addView(previewActions);
        space(panel,8); voiceDetail=text("正在准备中文语音…",13,TEAL); panel.addView(voiceDetail);
        panel.addView(text("优先使用推荐语音，不可用时自动尝试原有离线声音。推荐语音使用默认音色和语速，声音选择会自动记住。",12,MUTED)); space(panel,12);
        voiceConcise=voiceField(panel,"精简播报，缩短等待"); voiceConcise.setChecked(current.voiceConcise);
        voiceConcise.setOnCheckedChangeListener((v,checked) -> { if (service!=null) service.configureConcise(checked); });
        panel.addView(text("原有三种离线女声支持本机短句缓存；首次新句仍需合成。",12,MUTED));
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
        space(panel,8); panel.addView(text("需要确保离线时，可选择原有离线女声或系统离线中文。播报时暂时降低视频音量，结束后恢复；外部视频应用可能自行暂停。",12,MUTED));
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
            voiceSound=null; voiceSpeed=null; voiceConcise=null;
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
        voiceSound.setText(getString(R.string.voice_sound,s.voiceName==null ? RideAnnouncer.VOICE_NAMES[RideAnnouncer.DEV_TTS] : s.voiceName));
        voiceSpeed.setText(getString(s.voiceChoice==RideAnnouncer.DEV_TTS ? R.string.voice_backup_speed : R.string.voice_speed,voiceSpeedName(s.voiceSpeed)));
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
        new AlertDialog.Builder(this).setTitle(service.snapshot().voiceChoice==RideAnnouncer.DEV_TTS ? "选择备用声音的语速" : "选择语速")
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
    private void beginScan(boolean hr) { beginScan(hr,false); }
    private void beginScan(boolean hr,boolean quick) {
        running(() -> {
            if (!hr && current.quickStarting) service.cancelQuickRide();
            scanningHeart=hr; scanQuick=quick; scanResults=new ArrayList<>(); scanLabels.clear();
            LinearLayout panel=column(); panel.setPadding(dp(20),dp(8),dp(20),dp(8));
            scanMessage=text("正在准备扫描…",14,INK);
            scanMessage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            panel.addView(scanMessage);
            if (hr) {
                space(panel,10);
                panel.addView(text("手表需支持并开启对外心率广播；普通蓝牙配对不等于心率广播。GTR 4 首次使用先在 Zepp 完成绑定。",13,MUTED));
                scanAllDevices=RideUi.check(panel,"显示全部 BLE 设备（排查用）",false);
                scanAllDevices.setOnCheckedChangeListener((v,all) -> {
                    if (service!=null) service.showAllHeartDevices(all);
                });
            } else scanAllDevices=null;
            scanDeviceRows=column(); panel.addView(scanDeviceRows);
            ScrollView scroll=new ScrollView(this); scroll.addView(panel);
            scanDialog=new AlertDialog.Builder(this).setTitle(hr ? "选择心率设备" : "选择 C1 Lite")
                .setView(scroll).setNegativeButton("取消",null).setPositiveButton("重新扫描",null).create();
            scanDialog.setOnDismissListener(d -> { if (service!=null) service.stopScan(); });
            scanDialog.show();
            scanDialog.getButton(AlertDialog.BUTTON_POSITIVE).setMinHeight(dp(48));
            scanDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setMinHeight(dp(48));
            scanDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (service!=null) service.scan(hr,scanAllDevices!=null && scanAllDevices.isChecked());
            });
            service.scan(hr);
        });
    }
    @Override public void devices(List<BleController.Candidate> found,SensorScan scan) {
        if (scanDialog==null || !scanDialog.isShowing() || scan.heart!=scanningHeart) return;
        scanResults=new ArrayList<>(found);
        scanMessage.setText(scan.message());
        scanDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!scan.scanning);
        List<String> labels=new ArrayList<>();
        for (BleController.Candidate candidate:found) labels.add(candidate.label(scan.heart));
        if (labels.equals(scanLabels)) return;
        scanLabels.clear(); scanLabels.addAll(labels); scanDeviceRows.removeAllViews();
        for (int i=0;i<labels.size();i++) {
            final int position=i;
            space(scanDeviceRows,8);
            Button entry=button(labels.get(i),false,() -> selectScannedDevice(position));
            entry.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            scanDeviceRows.addView(entry,new LinearLayout.LayoutParams(-1,-2));
        }
    }
    private void selectScannedDevice(int position) {
        if (position>=scanResults.size() || service==null) return;
        BleController.Candidate candidate=scanResults.get(position);
        if (scanningHeart && !candidate.advertisesHeart) {
            new AlertDialog.Builder(this).setTitle("检查心率服务")
                .setMessage("此设备的广播尚未确认标准心率服务。仅在这是自己的手表或心率设备时继续；应用将连接并检查，不提供心率服务就会断开。")
                .setNegativeButton("返回",null).setPositiveButton("检查并连接",(d,w) -> connectScannedDevice(candidate)).show();
        } else connectScannedDevice(candidate);
    }
    private void connectScannedDevice(BleController.Candidate candidate) {
        if (service==null) return;
        scanDialog.dismiss();
        if (scanQuick && !scanningHeart) service.selectAndRide(candidate);
        else service.connect(candidate,scanningHeart);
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
        String previous=getPreferences(0).getString("lastVideo","");
        if (!previous.isEmpty()) {
            labels.add("继续上次本地视频");
            intents.add(new Intent(this,VideoActivity.class).setData(Uri.parse(previous))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        }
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
    private void openLocalVideo(Uri uri) {
        try { startActivity(new Intent(this,VideoActivity.class).setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
        catch (ActivityNotFoundException | SecurityException error) { toast("视频不可用，请重新选择"); }
    }
    private void history() {
        startActivity(new Intent(this,HistoryActivity.class));
    }
    private void about() {
        new AlertDialog.Builder(this).setTitle("骑伴 C1 · "+BuildConfig.VERSION_NAME)
            .setMessage("为 Keep C1 Lite 制作的独立开源应用。\n\n"
                +"一键开骑（首次选择单车）→ 显示悬浮条 → 打开视频 → 结束并保存。\n\n"
                +"骑行设置可自选悬浮指标、锁定位置、设定时长与快慢节奏；骑行记录可查看曲线、周统计、批量备份与恢复。\n\n"
                +"语音播报默认关闭；优先使用推荐中文语音，也可选原有三种离线女声或系统离线中文。推荐语音使用默认语速，原有声音可调速。\n\n"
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
