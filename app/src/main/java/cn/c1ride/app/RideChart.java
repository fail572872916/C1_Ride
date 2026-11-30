package cn.c1ride.app;

import android.content.Context;
import android.annotation.SuppressLint;
import android.graphics.*;
import android.view.View;
import android.view.MotionEvent;
import cn.c1ride.app.core.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import static cn.c1ride.app.RideStyle.*;

/** Effective-time plot. Missing samples and pause/resume events always break the path. */
@SuppressLint("ViewConstructor") // Created only from a validated local ride, never inflated from XML.
final class RideChart extends View {
    private final RideAnalysis ride;
    private final int metric;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final int maximum;
    private final boolean available;
    private RidePoint selected;
    private IntConsumer sampleListener;
    private final List<RidePoint> samples=new ArrayList<>();
    private float plotLeft,plotRight;
    RideChart(Context context,RideAnalysis ride,int metric,String label) {
        super(context); this.ride=ride; this.metric=metric;
        int max=-1;
        for (RidePoint p:ride.points) if (p.isSample()) { samples.add(p); max=Math.max(max,RideAnalysis.value(p,metric)); }
        available=max>=0; maximum=max<=0 ? 10 : (int)(Math.ceil(max/10.0)*10);
        setBackgroundColor(PAPER);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription(label+"曲线，横轴为有效骑行时间；缺失和暂停处断开。"+(available ? "最高 "+max : "暂无有效样本"));
    }
    void setSampleListener(IntConsumer listener) { sampleListener=listener; }
    void select(RidePoint point) { selected=point; invalidate(); }
    @Override public boolean performClick() { super.performClick(); return true; }
    @Override public boolean onTouchEvent(MotionEvent event) {
        if (sampleListener==null || samples.isEmpty()) return false;
        if (event.getAction()==MotionEvent.ACTION_DOWN) return true;
        if (event.getAction()==MotionEvent.ACTION_UP) {
            long target=(long)(Math.max(0,Math.min(1,(event.getX()-plotLeft)/Math.max(1,plotRight-plotLeft)))*ride.elapsedMs);
            int nearest=0; long distance=Long.MAX_VALUE;
            for (int i=0;i<samples.size();i++) { long delta=Math.abs(samples.get(i).elapsedMs-target); if (delta<distance) { nearest=i; distance=delta; } }
            sampleListener.accept(nearest); performClick(); return true;
        }
        return true;
    }
    private int dp(float n) { return RideStyle.dp(getContext(),n); }
    @Override protected void onMeasure(int widthSpec,int heightSpec) {
        float scale=getResources().getConfiguration().fontScale;
        setMeasuredDimension(MeasureSpec.getSize(widthSpec),dp((getResources().getConfiguration().screenWidthDp>=840 ? 260 : 190)+Math.min(2f,scale)*30));
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float font=12*getResources().getDisplayMetrics().scaledDensity;
        paint.setTextSize(font); paint.setTypeface(Typeface.DEFAULT);
        float left=Math.max(dp(42),paint.measureText(Integer.toString(maximum))+dp(14));
        float right=getWidth()-dp(14),top=dp(18)+font/2,bottom=getHeight()-font-dp(28);
        plotLeft=left; plotRight=right;
        paint.setStrokeWidth(dp(1)); paint.setStyle(Paint.Style.STROKE); paint.setColor(LINE);
        for (int i=0;i<3;i++) {
            float y=top+(bottom-top)*i/2; canvas.drawLine(left,y,right,y,paint);
        }
        paint.setStyle(Paint.Style.FILL); paint.setColor(MUTED); paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(Integer.toString(maximum),left-dp(8),top+font/3,paint);
        canvas.drawText("0",left-dp(8),bottom+font/3,paint);
        paint.setTextAlign(Paint.Align.LEFT); canvas.drawText("0:00",left,getHeight()-dp(12),paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(axisTime(ride.elapsedMs),right,getHeight()-dp(12),paint);
        if (!available) {
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("暂无有效样本",(left+right)/2,(top+bottom)/2,paint); return;
        }
        path.reset(); RidePoint before=null; float previousX=0,previousY=0; boolean segment=false;
        paint.setColor(metricColor(metric)); paint.setStrokeWidth(dp(2)); paint.setStrokeCap(Paint.Cap.ROUND);
        for (RidePoint p:ride.points) {
            int value=RideAnalysis.value(p,metric);
            if (!p.isSample() || value<0) {
                if (before!=null && !segment) canvas.drawCircle(previousX,previousY,dp(2),paint);
                before=null; segment=false; continue;
            }
            float x=left+(right-left)*p.elapsedMs/Math.max(1,ride.elapsedMs);
            float y=bottom-(bottom-top)*value/maximum;
            if (RideAnalysis.joins(before,p,metric)) { path.lineTo(x,y); segment=true; }
            else {
                if (before!=null && !segment) canvas.drawCircle(previousX,previousY,dp(2),paint);
                path.moveTo(x,y); segment=false;
            }
            before=p; previousX=x; previousY=y;
        }
        if (before!=null && !segment) canvas.drawCircle(previousX,previousY,dp(2),paint);
        paint.setStyle(Paint.Style.STROKE); canvas.drawPath(path,paint); paint.setStyle(Paint.Style.FILL);
        if (selected!=null) {
            float x=left+(right-left)*selected.elapsedMs/Math.max(1,ride.elapsedMs); paint.setColor(STRONG); paint.setStrokeWidth(dp(1));
            canvas.drawLine(x,top,x,bottom,paint);
            int value=RideAnalysis.value(selected,metric);
            if (value>=0) { paint.setColor(metricColor(metric)); canvas.drawCircle(x,bottom-(bottom-top)*value/maximum,dp(4),paint); }
        }
    }
    private static String axisTime(long ms) {
        long seconds=ms/1000;
        return seconds>=3600 ? String.format(Locale.ROOT,"%d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60)
            : String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60);
    }
}
