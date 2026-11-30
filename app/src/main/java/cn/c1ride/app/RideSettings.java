package cn.c1ride.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.*;
import cn.c1ride.app.core.RideTargets;
import static cn.c1ride.app.RideStyle.*;
import static cn.c1ride.app.RideUi.*;

final class RideSettings {
    private RideSettings() {}
    static void showSection(Activity a,RideService service,Runnable chooseBike,int section) {
        if (section==0) quick(a,service,chooseBike);
        else if (section==1) overlay(a,service);
        else targets(a,service);
    }
    static void show(Activity a,RideService service,Runnable chooseBike) {
        new AlertDialog.Builder(a).setTitle("骑行设置")
            .setItems(new String[]{"一键开骑","悬浮条外观与位置","时长目标与间歇提醒"},(d,which) -> {
                if (which==0) quick(a,service,chooseBike);
                else if (which==1) overlay(a,service);
                else targets(a,service);
            }).setNegativeButton("关闭",null).show();
    }
    private static void quick(Activity a,RideService service,Runnable chooseBike) {
        SharedPreferences prefs=a.getSharedPreferences("ride",0);
        LinearLayout panel=panel(a);
        panel.addView(text(a,service.hasRememberedBike() ? "已记住："+service.rememberedBikeName() : "首次开骑时选择 C1 Lite，即可记住单车。",15,INK));
        space(panel,12);
        CheckBox overlay=check(panel,"开始记录后开启悬浮条",prefs.getBoolean("quickOverlay",false));
        panel.addView(text(a,"需先允许悬浮窗权限。切到视频后显示；点击开骑才连接并记录，打开应用不会自动开始。",13,MUTED));
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("一键开骑").setView(scroll(a,panel))
            .setPositiveButton("保存",(d,w) -> prefs.edit().putBoolean("quickOverlay",overlay.isChecked()).apply())
            .setNeutralButton("重新选择单车",(d,w) -> chooseBike.run()).setNegativeButton("取消",null).create();
        dialog.show();
    }
    private static void overlay(Activity a,RideService service) {
        SharedPreferences prefs=a.getSharedPreferences("overlay",0);
        int mask=prefs.getInt("fields",15); LinearLayout panel=panel(a);
        panel.addView(text(a,"显示指标",14,INK));
        String[] names={"踏频","单车功率","心率（连接后显示）","骑行用时"}; CheckBox[] fields=new CheckBox[4];
        for (int i=0;i<4;i++) fields[i]=check(panel,names[i],(mask&(1<<i))!=0);
        space(panel,8);
        int opacity=Math.max(75,Math.min(100,prefs.getInt("opacity",95)));
        TextView value=text(a,"背景不透明度："+opacity+"%",14,INK); panel.addView(value);
        SeekBar seek=new SeekBar(a); seek.setMax(25); seek.setProgress(opacity-75); panel.addView(seek,new LinearLayout.LayoutParams(-1,dp(a,48)));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar,int p,boolean user) { value.setText(a.getString(R.string.overlay_opacity,p+75)); }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        CheckBox locked=check(panel,"锁定位置",prefs.getBoolean("locked",false));
        panel.addView(text(a,"锁定后不能拖动，点击返回与关闭仍可用。文字保持清晰；隐藏用时后仍保留记录状态标记。",13,MUTED));
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("悬浮条自定义").setView(scroll(a,panel))
            .setNegativeButton("取消",null).setPositiveButton("保存",null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int selected=0; for (int i=0;i<4;i++) if (fields[i].isChecked()) selected|=1<<i;
            if (selected==0) { Toast.makeText(a,"请至少选择一个指标",Toast.LENGTH_SHORT).show(); return; }
            service.configureOverlay(selected,seek.getProgress()+75,locked.isChecked()); dialog.dismiss();
        })); dialog.show();
    }
    private static EditText number(LinearLayout panel,String label,int value) {
        Activity a=(Activity)panel.getContext(); panel.addView(text(a,label,14,INK));
        EditText field=new EditText(a); field.setText(Integer.toString(value)); field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER); field.setMinHeight(dp(a,48)); field.setTextSize(16);
        field.setSelectAllOnFocus(true); field.setContentDescription(label); panel.addView(field); return field;
    }
    private static int value(EditText field,int min,int max,String error) {
        try {
            int n=Integer.parseInt(field.getText().toString().trim());
            if (n>=min && n<=max) return n;
        } catch (NumberFormatException ignored) {}
        field.setError(error); throw new IllegalArgumentException(error);
    }
    private static void targets(Activity a,RideService service) {
        RideTargets.Config config=service.targetConfig(); LinearLayout panel=panel(a);
        EditText goal=number(panel,"时长目标（分钟，0 关闭，最多 720）",config.goalMinutes);
        space(panel,8); CheckBox intervals=check(panel,"循环轻松 / 稍快节奏",config.intervals);
        EditText easy=number(panel,"轻松节奏（秒，15–3600）",config.easySeconds);
        EditText fast=number(panel,"稍快节奏（秒，15–3600）",config.fastSeconds);
        CheckBox sound=check(panel,"语音提醒",config.sound);
        panel.addView(text(a,"按有效骑行时间运行，从轻松节奏开始；暂停时停止推进。目标完成只提醒，记录继续。\n\n女声首次合成可能等待，过期提醒会跳过；关闭语音仍显示阶段与倒计时。",13,MUTED));
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("目标与间歇提醒").setView(scroll(a,panel))
            .setNegativeButton("取消",null).setPositiveButton("保存",null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                service.configureTargets(new RideTargets.Config(value(goal,0,720,"请输入 0–720"),intervals.isChecked(),
                    value(easy,15,3600,"请输入 15–3600"),value(fast,15,3600,"请输入 15–3600"),sound.isChecked()));
                dialog.dismiss();
            } catch (IllegalArgumentException ignored) {}
        })); dialog.show();
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
}
