package cn.c1ride.app;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import cn.c1ride.app.core.*;
import java.util.List;
import static cn.c1ride.app.RideStyle.*;

/** Bounded preview of real cadence samples. Omitted gaps never become connecting lines. */
final class RideSparkline extends View {
    static final class Data {
        final Path path=new Path();
        final boolean available;
        Data(List<RidePoint> points,RideAnalysis ride) {
            available=ride.validCount(0)>0;
            int step=Math.max(1,(points.size()+95)/96),previousBucket=-1;
            RidePoint previous=null; boolean gap=true;
            for (int i=0;i<points.size();i++) {
                RidePoint point=points.get(i);
                if (!RideAnalysis.joins(previous,point,0)) gap=true;
                if (point.isSample() && point.cadence>=0) {
                    int bucket=i/step;
                    if (bucket!=previousBucket || i==points.size()-2) {
                        float x=(float)point.elapsedMs/Math.max(1,ride.elapsedMs),y=1-point.cadence/(float)Math.max(10,ride.maximum(0));
                        if (gap) path.moveTo(x,y); else path.lineTo(x,y);
                        path.addCircle(x,y,.004f,Path.Direction.CW); path.moveTo(x,y);
                        previousBucket=bucket; gap=false;
                    }
                }
                previous=point;
            }
        }
    }
    private final Data data;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final Matrix matrix=new Matrix();
    RideSparkline(Context c) { this(c,null); }
    RideSparkline(Context c,Data data) { super(c); this.data=data; setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh) {
        super.onSizeChanged(w,h,oldw,oldh);
        if (data==null) return;
        matrix.setScale(w,h-dp(getContext(),4)); matrix.postTranslate(0,dp(getContext(),2));
        data.path.transform(matrix,path);
    }
    @Override protected void onDraw(Canvas canvas) {
        if (data==null || !data.available) return;
        paint.setColor(TEAL); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(getContext(),1.5f)); canvas.drawPath(path,paint);
    }
}
