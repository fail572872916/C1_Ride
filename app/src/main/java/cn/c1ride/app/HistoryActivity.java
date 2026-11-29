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
        page("骑行记录");
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { if (detail && !busy) loadHistory(); else if (!busy) finish(); }
        });
    }
    @Override public void onSaveInstanceState(Bundle out) {
        if (selectedName!=null) out.putString("selected",selectedName);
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
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(PAPER);
        ViewCompat.setOnApplyWindowInsetsListener(scroll,(view,insets) -> {
            androidx.core.graphics.Insets bars=insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left,bars.top,bars.right,bars.bottom); return insets;
        });
        FrameLayout center=new FrameLayout(this); scroll.addView(center);
        body=column(this); body.setPadding(dp(this,20),dp(this,16),dp(this,20),dp(this,24));
        center.addView(body,new FrameLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels,dp(this,880)),
            -2,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        body.addView(button(this,detail ? "返回全部记录" : "返回骑行",false,() -> {
            if (busy) return; if (detail) loadHistory(); else finish();
        })); space(body,16);
        body.addView(text(this,title,24,INK));
        state=text(this,"正在读取…",13,MUTED); body.addView(state); space(body,16); setContentView(scroll);
    }
    private void loadHistory() {
        if (!alive()) return; detail=false; selectedName=null; page("骑行记录"); setBusy(true,"正在读取本机记录…");
        File active=service==null ? null : service.activeFile();
        io.execute(() -> {
            List<File> files=records(); List<File> readable=new ArrayList<>(); List<RideAnalysis> analyses=new ArrayList<>(); int skipped=0;
            for (File file:files) {
                if (file.equals(active)) continue;
                try { analyses.add(new RideAnalysis(RideJournal.read(file),false)); readable.add(file); }
                catch (IOException | IllegalArgumentException error) { skipped++; }
            }
            int unreadable=skipped;
            RideLog.event("C1History","history_loaded records="+readable.size()+" unreadable="+unreadable+" activeExcluded="+(active!=null));
            main.post(() -> { if (alive()) showHistory(readable,analyses,unreadable,active!=null); });
        });
    }
    private void showHistory(List<File> files,List<RideAnalysis> analyses,int unreadable,boolean active) {
        setBusy(false,(active ? "本次骑行尚未保存，暂不纳入统计。\n" : "")+"本机 "+files.size()+" 条记录"
            +(unreadable>0 ? "；"+unreadable+" 条读取失败，原文件保留" : ""));
        body.addView(text(this,"最近 8 周",18,INK)); space(body,8);
        List<RideAnalysis.Week> weeks=RideAnalysis.weeks(analyses,System.currentTimeMillis(),TimeZone.getDefault(),8);
        long maximum=1; for (RideAnalysis.Week w:weeks) maximum=Math.max(maximum,w.elapsedMs);
        for (RideAnalysis.Week week:weeks) {
            TextView label=text(this,date(week.start,"MM.dd")+" 周起  ·  "+RideService.duration(week.elapsedMs)+"  ·  "+week.count+" 次",14,INK);
            body.addView(label);
            ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            bar.setMax(1000); bar.setProgress((int)(week.elapsedMs*1000/maximum));
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(TEAL));
            bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            body.addView(bar,new LinearLayout.LayoutParams(-1,dp(this,12))); space(body,8);
        }
        body.addView(text(this,"按本地周一分组，整次记录归入开始日期所在周；只统计有效骑行用时，包含中断记录已写入的时长。",12,MUTED));
        space(body,20); body.addView(text(this,"全部骑行",18,INK)); space(body,8);
        if (files.isEmpty()) body.addView(text(this,"结束并保存后，可在这里查看曲线。",14,MUTED));
        for (int i=0;i<files.size();i++) {
            File file=files.get(i); RideAnalysis ride=analyses.get(i);
            String label=date(ride.startedMs,"MM月dd日 HH:mm")+"  ·  "+RideService.duration(ride.elapsedMs)
                +(ride.interrupted ? "\n中断记录" : "");
            body.addView(button(this,label,false,() -> { if (!busy) openRide(file); }),new LinearLayout.LayoutParams(-1,-2)); space(body,8);
        }
        space(body,16);
        body.addView(button(this,"备份全部记录",true,this::backup),new LinearLayout.LayoutParams(-1,-2)); space(body,8);
        body.addView(button(this,"从备份恢复",false,() -> {
            if (!canArchive()) return; openBackup.launch(new String[]{"application/zip","application/octet-stream"});
        }),new LinearLayout.LayoutParams(-1,-2)); space(body,8);
        body.addView(text(this,"备份保留全部原始 CSV；恢复后按需生成 FIT。已有相同内容会跳过，同名的不同记录另存。声音、设备和设置不在备份内。",12,MUTED));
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
        setBusy(false,date(ride.startedMs,"yyyy年MM月dd日 HH:mm")+(ride.interrupted ? " · 中断记录" : ""));
        body.addView(text(this,RideService.duration(ride.elapsedMs),36,INK)); body.addView(text(this,"有效骑行用时（暂停不计入）",13,MUTED)); space(body,20);
        String[] labels={"踏频","单车功率","心率"},units={"rpm","W","bpm"};
        double[] means={ride.cadenceMean,ride.powerMean,ride.heartMean};
        for (int i=0;i<3;i++) {
            body.addView(text(this,labels[i]+"  ·  平均 "+(Double.isNaN(means[i]) ? "—" : String.format(Locale.CHINA,"%.1f",means[i]))+" "+units[i],16,INK)); space(body,8);
            body.addView(new RideChart(this,ride,i,labels[i]),new LinearLayout.LayoutParams(-1,-2)); space(body,16);
        }
        body.addView(text(this,"横轴为有效骑行时间；缺失、超过 5 秒的采样间隔和暂停处断线。均值为有效采样的算术平均，包含真实零值，排除缺失。功率为单车上报值。",12,MUTED)); space(body,16);
        body.addView(button(this,"导出 FIT",true,() -> export(csv,true)),new LinearLayout.LayoutParams(-1,-2)); space(body,8);
        body.addView(button(this,"导出 CSV",false,() -> export(csv,false)),new LinearLayout.LayoutParams(-1,-2));
    }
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
    @Override public void devices(List<BleController.Candidate> d,boolean heart,boolean scanning) {}
}
