package cn.c1ride.app;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import cn.c1ride.app.core.RideAnalysis;
import java.text.SimpleDateFormat;
import java.util.*;
import static cn.c1ride.app.RideStyle.*;

/** Eight local weeks, derived only from saved ride durations. */
final class WeekChart extends View {
    private final List<RideAnalysis.Week> weeks;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final SimpleDateFormat date=new SimpleDateFormat("MM.dd",Locale.CHINA);
    private final List<String> labels=new ArrayList<>();
    private final String maximumLabel;
    private long maximum=1;
    WeekChart(Context c) { this(c,Collections.emptyList()); }
    WeekChart(Context c,List<RideAnalysis.Week> weeks) {
        super(c); this.weeks=weeks; StringBuilder description=new StringBuilder("最近八周有效骑行用时。");
        for (RideAnalysis.Week w:weeks) { labels.add(date.format(new Date(w.start))); maximum=Math.max(maximum,w.elapsedMs); description.append(date.format(new Date(w.start)))
            .append(" 周起，").append(RideService.duration(w.elapsedMs)).append("，").append(w.count).append(" 次。"); }
        setContentDescription(description); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        maximumLabel="最高 "+RideService.duration(maximum==1 ? 0 : maximum);
    }
    @Override protected void onMeasure(int ws,int hs) {
        setMeasuredDimension(MeasureSpec.getSize(ws),dp(getContext(),getResources().getConfiguration().fontScale>=1.6f ? 265 : 190));
    }
    @Override protected void onDraw(Canvas c) {
        float font=11*getResources().getDisplayMetrics().scaledDensity,top=font*2.6f,bottom=getHeight()-font*2.4f;
        p.setTextSize(font); p.setTypeface(Typeface.DEFAULT); p.setStrokeWidth(dp(getContext(),1));
        p.setColor(LINE); c.drawLine(0,bottom,getWidth(),bottom,p);
        float step=getWidth()/8f,bar=Math.min(dp(getContext(),34),step*.48f);
        boolean compact=getWidth()<dp(getContext(),480) && getResources().getConfiguration().fontScale>=1.6f;
        for (int i=0;i<weeks.size();i++) {
            RideAnalysis.Week w=weeks.get(i); float x=step*(i+.5f),height=(bottom-top)*w.elapsedMs/maximum;
            p.setColor(w.elapsedMs==0 ? LINE : i==weeks.size()-1 ? TEAL : SILVER);
            c.drawRoundRect(x-bar/2,bottom-Math.max(dp(getContext(),2),height),x+bar/2,bottom,dp(getContext(),3),dp(getContext(),3),p);
            p.setColor(MUTED); p.setTextAlign(Paint.Align.CENTER);
            if (!compact || i%2==1) c.drawText(labels.get(i),x,bottom+font*1.6f,p);
        }
        p.setTextAlign(Paint.Align.LEFT); p.setColor(MUTED);
        c.drawText(maximumLabel,0,font,p);
    }
}
