package cn.c1ride.app;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Small offline line icons, drawn at 24 units without a font or external asset. */
final class RideIcon extends Drawable {
    static final int RIDE=0, VIDEO=1, HISTORY=2, SETTINGS=3, BIKE=4, HEART=5, VOICE=6,
        PLAY=7, NEXT=8, TARGET=9, OVERLAY=10, BACK=11;
    private final int kind,color;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;
    RideIcon(Context c,int kind,int color) { this.kind=kind; this.color=color; size=RideStyle.dp(c,24); }
    private void line(Canvas c,float... xy) {
        Path path=new Path(); path.moveTo(xy[0],xy[1]); for (int i=2;i<xy.length;i+=2) path.lineTo(xy[i],xy[i+1]); c.drawPath(path,p);
    }
    @Override public void draw(Canvas canvas) {
        int saved=canvas.save(); Rect b=getBounds(); canvas.translate(b.left,b.top); canvas.scale(b.width()/24f,b.height()/24f);
        p.setColor(color); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.65f); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        switch (kind) {
            case RIDE:
                canvas.drawArc(3,4,21,22,145,250,false,p); line(canvas,7,19,17,19); line(canvas,12,14,16,8);
                canvas.drawCircle(12,14,1.5f,p); line(canvas,5,10,7,11); line(canvas,11,5,11,7); line(canvas,18,12,20,12); break;
            case VIDEO: case OVERLAY:
                canvas.drawRoundRect(3,4,21,17,2,2,p); line(canvas,9,21,15,21); line(canvas,12,17,12,21);
                if (kind==VIDEO) line(canvas,10,8,15,11,10,14,10,8); else { line(canvas,6,9,14,9); line(canvas,6,12,12,12); } break;
            case HISTORY: line(canvas,3,4,3,21,21,21); line(canvas,6,16,10,11,14,14,20,6); break;
            case SETTINGS:
                for (int i=0;i<3;i++) { int y=6+6*i, x=i==1 ? 15 : 8; line(canvas,3,y,x-2,y); line(canvas,x+2,y,21,y); canvas.drawCircle(x,y,2,p); } break;
            case BIKE:
                canvas.drawCircle(6,17,4,p); canvas.drawCircle(19,17,4,p); line(canvas,6,17,10,9,14,17,6,17);
                line(canvas,10,9,17,9,19,17); line(canvas,16,5,18,5,17,9); line(canvas,8,7,12,7); break;
            case HEART:
                Path heart=new Path(); heart.moveTo(12,21); heart.cubicTo(10,18,2,13,2,8); heart.cubicTo(2,2,10,2,12,7);
                heart.cubicTo(14,2,22,2,22,8); heart.cubicTo(22,13,14,18,12,21); canvas.drawPath(heart,p);
                line(canvas,5,11,8,11,10,8,13,15,15,11,19,11); break;
            case VOICE: for (int i=0;i<5;i++) { int h=i%2==0 ? 5+i : 9; line(canvas,4+i*4,12-h,4+i*4,12+h); } break;
            case PLAY: line(canvas,8,4,20,12,8,20,8,4); break;
            case NEXT: line(canvas,9,5,16,12,9,19); break;
            case BACK: line(canvas,15,5,8,12,15,19); break;
            case TARGET: canvas.drawCircle(12,12,9,p); canvas.drawCircle(12,12,5,p); canvas.drawCircle(12,12,1,p); break;
            default: break;
        }
        canvas.restoreToCount(saved);
    }
    @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { p.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }
}
