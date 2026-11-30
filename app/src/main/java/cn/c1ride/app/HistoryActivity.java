package cn.c1ride.app;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.view.*;
import cn.c1ride.app.core.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import static cn.c1ride.app.RideStyle.*;
import static cn.c1ride.app.RideUi.*;

/** Local history, explicit SAF export and transactional merge. No external storage permissions. */
public final class HistoryActivity extends ComponentActivity implements RideService.Listener {
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private RideService service;
    private boolean bound,loaded,busy,detail;
    private LinearLayout body;
    private LinearLayout detailActions;
    private RideShell shell;
    private int listScroll,detailScroll,selectedMetric,selectedSample;
    private String focusRecord;
    private List<File> allFiles=new ArrayList<>();
    private List<RidePoint> samples=new ArrayList<>();
    private FrameLayout chartFrame;
    private RideChart chart;
    private SeekBar sampleSeek;
    private TextView sampleReadout;
    private Button[] metricButtons;
    private TextView state;
    private File exportSource;
    private Uri importSource;
    private String selectedName;
    private RideBackup.Plan pendingImport;
    private final ActivityResultLauncher<Intent> createDocument=registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(),result -> {
            File source=exportSource; exportSource=null;
            Uri target=result.getData()==null ? null : result.getData().getData();
            if (result.getResultCode()!=RESULT_OK || target==null || source==null) {
                RideLog.event("C1History","document_export_cancelled_or_unavailable"); return;
            }
            String kind=source.getName().endsWith(".zip") ? "backup" : source.getName().endsWith(".fit") ? "fit" : "csv";
            RideLog.event("C1History","document_export_started type="+kind);
            setBusy(true,"正在导出…");
            io.execute(() -> {
                String message; boolean success=true;
                try (InputStream in=new FileInputStream(source);
                     OutputStream out=getContentResolver().openOutputStream(target,"wt")) {
                    if (out==null) throw new IOException("Destination unavailable");
                    byte[] buffer=new byte[16384]; int n; while ((n=in.read(buffer))!=-1) out.write(buffer,0,n);
                    message=source.getName().endsWith(".zip") ? "全部记录已备份" : "记录已导出";
                } catch (IOException | SecurityException error) {
                    success=false; RideLog.warning("C1History","document_export_failed",error);
                    message="导出失败，应用内原记录仍保留";
                }
                RideLog.event("C1History","document_export_finished type="+kind+" success="+success);
                String done=message; main.post(() -> { if (alive()) { setBusy(false,done); toast(done); } });
            });
        });
    private final ActivityResultLauncher<String[]> openBackup=registerForActivityResult(
        new ActivityResultContracts.OpenDocument(),uri -> {
            RideLog.event("C1History",uri==null ? "backup_selection_cancelled" : "backup_selected serviceBound="+(service!=null)+" busy="+busy);
            importSource=uri; inspectPendingBackup();
        });
    private final ServiceConnection connection=new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name,IBinder binder) {
            RideLog.event("C1History","service_bound pendingBackup="+(importSource!=null));
            service=((RideService.LocalBinder)binder).service(); service.addListener(HistoryActivity.this);
            if (!loaded) { loaded=true; if (selectedName!=null) openRide(record(selectedName)); else loadHistory(); }
            inspectPendingBackup();
        }
        @Override public void onServiceDisconnected(ComponentName name) { service=null; }
    };
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved); WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        if (saved!=null) {
            selectedName=saved.getString("selected");
            listScroll=saved.getInt("listScroll"); detailScroll=saved.getInt("detailScroll");
            selectedMetric=saved.getInt("metric"); selectedSample=saved.getInt("sample"); focusRecord=saved.getString("focusRecord");
            String incoming=saved.getString("import");
            if (incoming!=null) importSource=Uri.parse(incoming);
            String source=saved.getString("export");
            if (source!=null) {
                File f=new File(source);
                try {
                    String path=f.getCanonicalPath();
                    if (path.startsWith(RideService.ridesDirectory(this).getCanonicalPath()+File.separator)
                            || path.equals(new File(getCacheDir(),"c1ride-records.zip").getCanonicalPath())) exportSource=f;
                } catch (IOException ignored) {}
            }
        }
        if (saved==null) selectedName=getIntent().getStringExtra("record");
        page("骑行记录");
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { if (detail && !busy) loadHistory(); else if (!busy) finish(); }
        });
    }
    @Override public void onSaveInstanceState(Bundle out) {
        if (selectedName!=null) out.putString("selected",selectedName);
        out.putInt("listScroll",detail ? listScroll : shell.scroll.getScrollY());
        out.putInt("detailScroll",detail ? shell.scroll.getScrollY() : 0);
        out.putInt("metric",selectedMetric); out.putInt("sample",selectedSample); out.putString("focusRecord",focusRecord);
        if (exportSource!=null) out.putString("export",exportSource.getAbsolutePath());
        if (importSource!=null) out.putString("import",importSource.toString());
        super.onSaveInstanceState(out);
    }
    @Override public void onStart() {
        super.onStart(); bound=bindService(new Intent(this,RideService.class),connection,BIND_AUTO_CREATE);
    }
    @Override public void onStop() {
        if (service!=null) service.removeListener(this);
        if (bound) unbindService(connection); bound=false; service=null; super.onStop();
    }
    @Override public void onDestroy() {
        if (pendingImport!=null) pendingImport.close();
        io.shutdown(); super.onDestroy();
    }
    private boolean alive() { return !isFinishing() && !isDestroyed(); }
    private void toast(String words) { Toast.makeText(this,words,Toast.LENGTH_LONG).show(); }
    private void setBusy(boolean value,String message) { busy=value; if (state!=null) state.setText(message); }
    private void page(String title) {
        shell=new RideShell(this,2,title,detail ? "每一次踩踏，都有迹可循" : "只保存在这台设备",this::navigate);
        body=shell.body;
        if (detail) {
            detailActions=new LinearLayout(this); detailActions.setGravity(Gravity.CENTER_VERTICAL);
            Button back=button(this,"‹  返回记录",false,() -> { if (!busy) loadHistory(); });
            back.setBackground(interactive(this,PAPER,10,true));
            detailActions.addView(back,new LinearLayout.LayoutParams(-2,-2));
            detailActions.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
            body.addView(detailActions); space(body,12);
        }
        state=text(this,"正在读取…",13,MUTED); body.addView(state); space(body,16);
    }
    private void navigate(int page) {
        if (busy) return;
        if (page==2) { if (detail) loadHistory(); return; }
        startActivity(new Intent(this,MainActivity.class).putExtra("page",page)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)); finish();
    }
    private void loadHistory() {
        if (!alive()) return; detail=false; selectedName=null; page("骑行记录"); setBusy(true,"正在读取本机记录…");
        File active=service==null ? null : service.activeFile();
        io.execute(() -> {
            List<File> files=records(); List<File> readable=new ArrayList<>(); List<RideAnalysis> analyses=new ArrayList<>();
            List<RideSparkline.Data> traces=new ArrayList<>(); int skipped=0;
            for (File file:files) {
                if (file.equals(active)) continue;
                try {
                    List<RidePoint> points=RideJournal.read(file); RideAnalysis ride=new RideAnalysis(points,false);
                    traces.add(new RideSparkline.Data(points,ride)); analyses.add(ride); readable.add(file);
                } catch (IOException | IllegalArgumentException error) { skipped++; }
            }
            int unreadable=skipped;
            RideLog.event("C1History","history_loaded records="+readable.size()+" unreadable="+unreadable+" activeExcluded="+(active!=null));
            main.post(() -> { if (alive()) showHistory(readable,analyses,traces,unreadable,active!=null); });
        });
    }
    private void showHistory(List<File> files,List<RideAnalysis> analyses,List<RideSparkline.Data> traces,int unreadable,boolean active) {
        allFiles=new ArrayList<>(files);
        setBusy(false,(active ? "本次骑行尚未保存，暂不纳入统计。\n" : "")+"本机 "+files.size()+" 条记录"
            +(unreadable>0 ? "；"+unreadable+" 条读取失败，原文件保留" : ""));
        List<RideAnalysis.Week> weeks=RideAnalysis.weeks(analyses,System.currentTimeMillis(),TimeZone.getDefault(),8);
        long total=0; for (RideAnalysis ride:analyses) total+=ride.elapsedMs;
        LinearLayout overview=card(this); overview.addView(heading(this,"最近 8 周",18)); space(overview,8);
        overview.addView(text(this,"全部有效用时  "+RideService.duration(total)+"  ·  "+files.size()+" 次",14,SILVER));
        overview.addView(new WeekChart(this,weeks),new LinearLayout.LayoutParams(-1,-2));
        overview.addView(text(this,"按本地周一分组，整次记录归入开始周；只累计有效用时，包含中断记录已写入的时长。",12,MUTED));
        body.addView(overview); space(body,24); body.addView(heading(this,"全部骑行",18)); space(body,12);
        if (files.isEmpty()) {
            LinearLayout empty=card(this); empty.addView(heading(this,"你的第一条记录，等你出发",18)); space(empty,10);
            empty.addView(text(this,"一键开骑，结束并保存后，可在这里查看真实曲线。",14,MUTED)); space(empty,14);
            empty.addView(button(this,"返回骑行座舱",true,() -> navigate(0))); body.addView(empty);
        }
        View focused=null;
        for (int i=0;i<files.size();i++) {
            File file=files.get(i); RideAnalysis ride=analyses.get(i);
            LinearLayout row=card(this); row.setBackground(interactive(this,WHITE,14,true));
            boolean compact=shell.wide && getResources().getConfiguration().fontScale<1.6f;
            if (compact) row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout words=column(this);
            LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(heading(this,date(ride.startedMs,"MM月dd日  HH:mm"),16),new LinearLayout.LayoutParams(0,-2,1));
            words.addView(top);
            TextView duration=heading(this,RideService.duration(ride.elapsedMs),28); words.addView(duration);
            words.addView(text(this,"有效用时  ·  "+(ride.interrupted ? "中断记录" : "本机记录"),12,ride.interrupted ? AMBER : MUTED));
            row.addView(words,new LinearLayout.LayoutParams(compact ? 0 : -1,-2,compact ? 1 : 0));
            if (!compact) space(row,10);
            row.addView(new RideSparkline(this,traces.get(i)),new LinearLayout.LayoutParams(compact ? dp(this,180) : -1,dp(this,34)));
            LinearLayout averages=column(this); averages.setPadding(compact ? dp(this,28) : 0,dp(this,8),dp(this,16),0);
            averages.addView(text(this,"平均踏频 "+mean(ride.cadenceMean)+" rpm",13,TEAL));
            averages.addView(text(this,"单车功率 "+mean(ride.powerMean)+" W",12,MUTED));
            row.addView(averages,new LinearLayout.LayoutParams(compact ? dp(this,215) : -1,-2));
            if (compact) { TextView arrow=text(this,"›",24,MUTED); arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); row.addView(arrow); }
            row.setFocusable(true); row.setOnClickListener(v -> {
                if (!busy) { listScroll=shell.scroll.getScrollY(); focusRecord=file.getName(); selectedSample=0; detailScroll=0; openRide(file); }
            });
            body.addView(row,new LinearLayout.LayoutParams(-1,-2)); space(body,10);
            if (file.getName().equals(focusRecord)) focused=row;
        }
        space(body,12); LinearLayout archive=card(this); archive.addView(heading(this,"给记录留一份备份",18)); space(archive,12);
        LinearLayout actions=actions(this);
        pair(actions,button(this,"备份全部记录",true,this::backup),button(this,"从备份恢复",false,() -> {
            if (canArchive()) openBackup.launch(new String[]{"application/zip","application/octet-stream"});
        })); archive.addView(actions); space(archive,12);
        archive.addView(text(this,"备份仅含原始 CSV 与校验清单。恢复时重复跳过、同名不同内容另存，保留已有记录；不包含声音、设备和设置。",12,MUTED));
        body.addView(archive);
        View focus=focused; shell.scroll.post(() -> { if (focus!=null) focus.requestFocus(); shell.scroll.scrollTo(0,listScroll); });
        inspectPendingBackup();
    }

    private List<File> records() {
        File[] list=RideService.ridesDirectory(this).listFiles((d,n) -> n.endsWith(".csv"));
        List<File> files=new ArrayList<>(); if (list!=null) Collections.addAll(files,list);
        files.sort((a,b) -> b.getName().compareTo(a.getName())); return files;
    }
    private File record(String name) {
        if (name==null || !name.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,119}\\.csv")) return null;
        return new File(RideService.ridesDirectory(this),name);
    }
    private void openRide(File csv) {
        if (csv==null) { loadHistory(); return; }
        detail=true; selectedName=csv.getName(); page("单次骑行"); setBusy(true,"正在读取曲线…");
        io.execute(() -> {
            try {
                RideAnalysis ride=new RideAnalysis(RideJournal.read(csv));
                main.post(() -> { if (alive()) showRide(csv,ride); });
            } catch (IOException | IllegalArgumentException error) {
                RideLog.warning("C1History","ride_detail_failed",error);
                main.post(() -> { if (alive()) setBusy(false,"读取失败，原记录仍保留。请返回全部记录。"); });
            }
        });
    }
    private void showRide(File csv,RideAnalysis ride) {
        setBusy(false,date(ride.startedMs,"yyyy年MM月dd日  HH:mm")+(ride.interrupted ? " · 中断记录" : " · 已保存"));
        if (allFiles.isEmpty()) { allFiles=records(); File active=service==null ? null : service.activeFile(); if (active!=null) allFiles.remove(active); }
        int position=allFiles.indexOf(csv);
        ImageButton previous=recordArrow(RideIcon.BACK,"较新记录",() -> openSibling(position-1));
        ImageButton next=recordArrow(RideIcon.NEXT,"较早记录",() -> openSibling(position+1));
        previous.setEnabled(position>0); next.setEnabled(position>=0 && position+1<allFiles.size());
        previous.setAlpha(previous.isEnabled() ? 1 : .35f); next.setAlpha(next.isEnabled() ? 1 : .35f);
        detailActions.addView(previous,new LinearLayout.LayoutParams(dp(this,48),dp(this,48)));
        LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(dp(this,48),dp(this,48)); np.setMarginStart(dp(this,8)); detailActions.addView(next,np);
        boolean split=shell.wide && getResources().getConfiguration().fontScale<1.6f;
        boolean large=getResources().getConfiguration().fontScale>=1.6f;
        LinearLayout summary=new LinearLayout(this); if (!split) summary.setOrientation(LinearLayout.VERTICAL);
        summary.setPadding(0,dp(this,8),0,dp(this,18));
        LinearLayout duration=column(this); duration.setPadding(0,0,dp(this,20),dp(this,12)); duration.addView(text(this,"有效骑行用时",12,MUTED));
        TextView elapsed=heading(this,RideService.duration(ride.elapsedMs),36); elapsed.setTextDirection(View.TEXT_DIRECTION_LTR); duration.addView(elapsed);
        duration.addView(text(this,"暂停不计入 · 停踩继续计时",12,MUTED));
        summary.addView(duration,new LinearLayout.LayoutParams(split ? 0 : -1,-2,split ? 1.2f : 0));
        LinearLayout metrics=new LinearLayout(this);
        boolean vertical=large;
        if (vertical) metrics.setOrientation(LinearLayout.VERTICAL);
        String[] labels={"踏频","单车功率","心率"},units={"rpm","W","bpm"}; double[] means={ride.cadenceMean,ride.powerMean,ride.heartMean};
        for (int metric=0;metric<3;metric++) {
            LinearLayout box=column(this); box.setPadding(split ? dp(this,16) : 0,dp(this,6),dp(this,12),dp(this,12));
            box.addView(text(this,"平均"+labels[metric],12,metricColor(metric)));
            box.addView(heading(this,mean(means[metric]),28));
            box.addView(text(this,units[metric]+" · 峰值 "+number(ride.maximum(metric)),12,MUTED));
            metrics.addView(box,new LinearLayout.LayoutParams(vertical ? -1 : 0,-2,vertical ? 0 : 1));
        }
        summary.addView(metrics,new LinearLayout.LayoutParams(split ? 0 : -1,-2,split ? 3 : 0)); body.addView(summary); line(body); space(body,24);
        LinearLayout columns=new LinearLayout(this); if (!split) columns.setOrientation(LinearLayout.VERTICAL); body.addView(columns);
        LinearLayout chartPanel=column(this); chartPanel.addView(heading(this,"这一程的节奏",18)); space(chartPanel,12);
        LinearLayout tabs=actions(this);
        // Large text uses one whole target per row rather than shrinking the labels.
        if (getResources().getConfiguration().fontScale>=1.6f) tabs.setOrientation(LinearLayout.VERTICAL);
        metricButtons=new Button[3];
        for (int i=0;i<3;i++) {
            final int metric=i; Button tab=button(this,labels[i],false,() -> selectMetric(ride,metric)); metricButtons[i]=tab;
            LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(tabs.getOrientation()==LinearLayout.VERTICAL ? -1 : 0,-2,tabs.getOrientation()==LinearLayout.VERTICAL ? 0 : 1);
            if (i>0) { if (tabs.getOrientation()==LinearLayout.VERTICAL) tp.topMargin=dp(this,6); else tp.setMarginStart(dp(this,6)); } tabs.addView(tab,tp);
        }
        chartPanel.addView(tabs); space(chartPanel,10); chartFrame=new FrameLayout(this); chartPanel.addView(chartFrame,new LinearLayout.LayoutParams(-1,-2));
        samples=new ArrayList<>(); for (RidePoint point:ride.points) if (point.isSample()) samples.add(point);
        sampleReadout=text(this,"",14,TEAL); sampleReadout.setPadding(0,dp(this,12),0,dp(this,6)); chartPanel.addView(sampleReadout);
        sampleSeek=new SeekBar(this); sampleSeek.setMax(Math.max(0,samples.size()-1)); sampleSeek.setMinimumHeight(dp(this,48));
        sampleSeek.setContentDescription("查看单个真实采样，滑动选择样本"); sampleSeek.setEnabled(!samples.isEmpty());
        sampleSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s,int p,boolean user) { selectedSample=p; updateSample(); }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        }); chartPanel.addView(sampleSeek,new LinearLayout.LayoutParams(-1,dp(this,48))); selectedSample=Math.max(0,Math.min(selectedSample,samples.size()-1)); sampleSeek.setProgress(selectedSample);
        chartPanel.addView(text(this,"横轴为有效用时。点按曲线或滑动查看样本；缺失、暂停及超过 5 秒的间隔会断开。",12,MUTED));
        columns.addView(chartPanel,new LinearLayout.LayoutParams(split ? 0 : -1,-2,split ? 1 : 0)); selectMetric(ride,selectedMetric);
        LinearLayout side=column(this); LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(split ? dp(this,250) : -1,-2);
        if (split) sp.setMarginStart(dp(this,26)); else sp.topMargin=dp(this,24); columns.addView(side,sp);
        LinearLayout completeness=card(this); completeness.addView(heading(this,"数据完整性",18)); space(completeness,10);
        completeness.addView(text(this,"有效样本 / 总样本",12,MUTED)); space(completeness,12);
        for (int i=0;i<3;i++) {
            int valid=ride.validCount(i);
            completeness.addView(text(this,labels[i]+"   "+valid+" / "+ride.sampleCount,14,metricColor(i)));
            ProgressBar coverage=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal); coverage.setMax(Math.max(1,ride.sampleCount)); coverage.setProgress(valid);
            coverage.setProgressTintList(android.content.res.ColorStateList.valueOf(metricColor(i))); coverage.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(LINE));
            coverage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,dp(this,4)); cp.topMargin=dp(this,10); cp.bottomMargin=dp(this,8); completeness.addView(coverage,cp);
            completeness.addView(text(this,valid==0 ? "没有有效样本" : "缺失 "+(ride.sampleCount-valid)+" 个样本",12,MUTED)); space(completeness,16);
        }
        line(completeness);
        space(completeness,12);
        completeness.addView(text(this,"平均值为有效样本的算术平均，包含真实 0、排除缺失；不是时长加权平均。有效 / 总样本数不代表整程时长覆盖率。功率为单车上报值，未作仪器校准。",12,MUTED));
        if (ride.interrupted) { space(completeness,10); completeness.addView(text(this,"这是一条中断记录，仅呈现已写入的样本与时长；可重新导出 FIT。",13,AMBER)); }
        side.addView(completeness); space(side,16);
        LinearLayout exports=actions(this); pair(exports,button(this,"导出 FIT",true,() -> export(csv,true)),button(this,"导出 CSV",false,() -> export(csv,false))); side.addView(exports);
        if (detailScroll>0) { int y=detailScroll; detailScroll=0; shell.scroll.post(() -> shell.scroll.scrollTo(0,y)); }
    }
    private ImageButton recordArrow(int icon,String label,Runnable action) {
        ImageButton button=new ImageButton(this); button.setImageDrawable(new RideIcon(this,icon,TEAL));
        button.setPadding(dp(this,13),dp(this,13),dp(this,13),dp(this,13)); button.setContentDescription(label); button.setTooltipText(label);
        button.setBackground(outlined(this,PAPER,8)); button.setOnClickListener(v -> action.run()); return button;
    }
    private void openSibling(int position) {
        if (busy || position<0 || position>=allFiles.size()) return;
        selectedSample=0; detailScroll=0; openRide(allFiles.get(position));
    }
    private void selectMetric(RideAnalysis ride,int metric) {
        selectedMetric=Math.max(0,Math.min(2,metric)); chartFrame.removeAllViews();
        chart=new RideChart(this,ride,selectedMetric,new String[]{"踏频","单车功率","心率"}[selectedMetric]);
        chart.setSampleListener(index -> { sampleSeek.setProgress(index); selectedSample=index; updateSample(); });
        chartFrame.addView(chart,new FrameLayout.LayoutParams(-1,-2));
        for (int i=0;i<3;i++) {
            metricButtons[i].setSelected(i==selectedMetric); metricButtons[i].setTextColor(i==selectedMetric ? metricColor(i) : MUTED);
            android.graphics.drawable.LayerDrawable background=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                interactive(this,i==selectedMetric ? WHITE : PAPER,0,true),surface(this,i==selectedMetric ? metricColor(i) : LINE,0)});
            background.setLayerHeight(1,dp(this,i==selectedMetric ? 2 : 1)); background.setLayerGravity(1,Gravity.BOTTOM);
            metricButtons[i].setBackground(background);
            metricButtons[i].setContentDescription(new String[]{"踏频","单车功率","心率"}[i]+(i==selectedMetric ? "，当前曲线" : ""));
        }
        sampleReadout.setTextColor(metricColor(selectedMetric));
        sampleSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(metricColor(selectedMetric)));
        sampleSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(metricColor(selectedMetric))); updateSample();
    }
    private void updateSample() {
        if (chart==null || sampleReadout==null) return;
        if (samples.isEmpty()) { sampleReadout.setText("没有采样数据"); chart.select(null); return; }
        selectedSample=Math.max(0,Math.min(selectedSample,samples.size()-1)); RidePoint point=samples.get(selectedSample);
        String[] labels={"踏频","单车功率","心率"},units={"rpm","W","bpm"};
        sampleReadout.setText(getString(R.string.history_sample,selectedSample+1,samples.size(),RideService.duration(point.elapsedMs),
            labels[selectedMetric],number(RideAnalysis.value(point,selectedMetric)),units[selectedMetric]));
        chart.select(point);
    }
    private static String mean(double value) { return Double.isNaN(value) ? "—" : String.format(Locale.CHINA,"%.1f",value); }
    private static String number(int value) { return value<0 ? "—" : Integer.toString(value); }

    private boolean canArchive() {
        if (busy) return false;
        if (service==null) { toast("正在准备，请稍候重试"); return false; }
        RideService.Snapshot s=service.snapshot();
        if (s.hasRide || s.quickStarting || s.archiveBusy) { toast("请先结束并保存骑行，再备份或恢复"); return false; }
        return true;
    }
    private void backup() {
        if (!canArchive()) return;
        RideService owner=service; if (!owner.beginArchive()) return;
        RideLog.event("C1History","backup_creation_started");
        setBusy(true,"正在校验全部记录并创建备份…");
        io.execute(() -> {
            File archive=new File(getCacheDir(),"c1ride-records.zip"); String error=null; int count=0;
            try (OutputStream out=new FileOutputStream(archive)) { count=RideBackup.write(out,records()); }
            catch (IOException failure) {
                RideLog.warning("C1History","backup_creation_failed",failure);
                error="备份未完成：记录可能损坏或超过大小限制。原文件仍保留。"; archive.delete();
            }
            if (error==null) RideLog.event("C1History","backup_created records="+count);
            String failure=error; int total=count;
            main.post(() -> {
                owner.endArchive(); if (!alive()) return;
                setBusy(false,failure==null ? "已校验 "+total+" 条记录，请选择备份位置" : failure);
                if (failure==null) saveDocument(archive,"application/zip","C1Ride-"+date(System.currentTimeMillis(),"yyyyMMdd-HHmm")+".zip");
            });
        });
    }
    private void inspectBackup(Uri uri) {
        if (!canArchive()) return; setBusy(true,"正在完整校验备份…");
        RideLog.event("C1History","backup_validation_started");
        io.execute(() -> {
            RideBackup.Plan plan=null;
            try (InputStream in=getContentResolver().openInputStream(uri)) {
                if (in==null) throw new IOException("Backup unavailable");
                plan=RideBackup.stage(in,getCacheDir());
            } catch (IOException | SecurityException error) {
                RideLog.warning("C1History","backup_validation_failed",error);
                main.post(() -> { if (alive()) setBusy(false,"无法恢复：备份格式、内容或校验值无效。原记录未改动。"); }); return;
            }
            RideBackup.Plan verified=plan;
            RideLog.event("C1History","backup_validated records="+verified.count());
            main.post(() -> {
                if (!alive()) { verified.close(); return; }
                setBusy(false,"备份校验通过"); pendingImport=verified;
                new AlertDialog.Builder(this).setTitle("恢复 "+verified.count()+" 条记录？")
                    .setMessage("合并到本机记录；相同内容跳过，同名但不同内容另存。现有记录保留。")
                    .setNegativeButton("取消",null).setPositiveButton("恢复",(d,w) -> restore(verified))
                    .setOnDismissListener(d -> { if (pendingImport==verified) { pendingImport=null; verified.close(); } }).show();
            });
        });
    }
    /** SAF results can arrive before onStart has rebound the service. Keep the selection until ready. */
    private void inspectPendingBackup() {
        if (importSource==null || service==null || busy || !alive()) return;
        Uri source=importSource; importSource=null; inspectBackup(source);
    }
    private void restore(RideBackup.Plan plan) {
        if (!canArchive()) return;
        RideService owner=service; if (!owner.beginArchive()) return;
        pendingImport=null; setBusy(true,"正在合并记录…");
        RideLog.event("C1History","restore_started");
        io.execute(() -> {
            String message;
            try (RideBackup.Plan staged=plan) {
                RideBackup.Result result=staged.restore(RideService.ridesDirectory(this));
                RideLog.event("C1History","restore_completed imported="+result.imported+" duplicates="+result.duplicates+" renamed="+result.renamed);
                message="恢复完成：新增 "+result.imported+" 条，跳过重复 "+result.duplicates+" 条，另存同名 "+result.renamed+" 条。";
            } catch (IOException error) {
                RideLog.warning("C1History","restore_failed",error);
                message="恢复未完成，现有记录保留；请检查存储空间后重试。";
            }
            String done=message;
            main.post(() -> {
                owner.endArchive(); if (!alive()) return;
                setBusy(false,done); toast(done); loadHistory();
            });
        });
    }
    private void export(File csv,boolean fit) {
        if (busy) return; setBusy(true,"正在准备导出…");
        RideLog.event("C1History","export_preparation_started type="+(fit ? "fit" : "csv"));
        io.execute(() -> {
            try {
                File file=fit ? RideService.fitFor(csv) : csv;
                if (fit && !file.exists()) FitExporter.write(file,RideJournal.read(csv));
                main.post(() -> { if (alive()) { setBusy(false,"请选择导出位置"); saveDocument(file,fit ? "application/octet-stream" : "text/csv",file.getName()); } });
            } catch (IOException error) {
                RideLog.warning("C1History","export_preparation_failed",error);
                main.post(() -> { if (alive()) setBusy(false,"导出准备失败，原记录仍保留。"); });
            }
        });
    }
    private void saveDocument(File file,String type,String title) {
        exportSource=file;
        createDocument.launch(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(type).putExtra(Intent.EXTRA_TITLE,title));
    }
    private static String date(long time,String format) { return new SimpleDateFormat(format,Locale.CHINA).format(new Date(time)); }
    @Override public void changed(RideService.Snapshot s) {}
    @Override public void devices(List<BleController.Candidate> d,SensorScan scan) {}
}
