package cn.c1ride.app;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import static cn.c1ride.app.RideStyle.*;

/** Approved smooth 270-degree dial. Missing is never rendered as a measured zero. */
final class CadenceGauge extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc=new RectF();
    private static final Typeface NUMBER=Typeface.create("sans-serif-condensed",Typeface.BOLD);
    private int cadence=-1;
    CadenceGauge(Context c) { super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES); update(-1); }
    void update(int value) {
        if (cadence!=value || getContentDescription()==null) {
            cadence=value; setContentDescription(value<0 ? "踏频，暂无有效读数" : "踏频 "+value+" 转每分钟"); invalidate();
        }
    }
    @Override protected void onMeasure(int ws,int hs) {
        int width=resolveSize(dp(getContext(),360),ws);
        setMeasuredDimension(width,resolveSize(Math.round(Math.min(width,dp(getContext(),360))*.82f),hs));
    }
    private void words(Canvas c,String text,float x,float y,float size,int color,boolean bold) {
        p.setStyle(Paint.Style.FILL); p.setColor(color); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(size);
        p.setTypeface(bold ? NUMBER : Typeface.DEFAULT);
        c.drawText(text,x,y-(p.ascent()+p.descent())/2,p);
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c); float density=getResources().getDisplayMetrics().density;
        float w=Math.min(getWidth(),dp(getContext(),360)),cx=getWidth()/2f,r=w*.34f;
        float small=Math.min(12*getResources().getDisplayMetrics().scaledDensity,14*density);
        float cy=Math.max(getHeight()*.53f,r+26*density+small);
        p.setColor(LINE); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1*density);
        c.drawCircle(cx,cy,r-18*density,p);
        p.setStrokeWidth(4*density); p.setStrokeCap(Paint.Cap.ROUND);
        arc.set(cx-r,cy-r,cx+r,cy+r); c.drawArc(arc,135,270,false,p);
        if (cadence>=0) { p.setColor(TEAL); c.drawArc(arc,135,270*Math.min(120,cadence)/120f,false,p); }
        for (int i=0;i<=24;i++) {
            double angle=Math.toRadians(135+i*270f/24); boolean major=i%4==0;
            float outer=r+12*density,inner=outer-(major ? 10 : 6)*density;
            p.setColor(major ? MUTED : STRONG); p.setStrokeWidth((major ? 1.5f : 1)*density);
            c.drawLine(cx+(float)Math.cos(angle)*inner,cy+(float)Math.sin(angle)*inner,
                cx+(float)Math.cos(angle)*outer,cy+(float)Math.sin(angle)*outer,p);
            if (major) words(c,Integer.toString(i*5),cx+(float)Math.cos(angle)*(r+26*density),
                cy+(float)Math.sin(angle)*(r+26*density),small*.85f,MUTED,false);
        }
        words(c,"踏频",cx,cy-r*.54f,small,MUTED,false);
        words(c,cadence<0 ? "—" : Integer.toString(cadence),cx,cy-r*.02f,w*.25f,INK,true);
        words(c,"rpm",cx,cy+r*.43f,small*1.1f,TEAL,false);
        words(c,"每分钟踩踏转数",cx,cy+r*.83f,small*.86f,MUTED,false);
    }
}
