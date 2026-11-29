package cn.c1ride.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;

/** Shared palette for the dashboard, controls and video overlay. */
final class RideStyle {
    static final int INK=0xFF183740, MUTED=0xFF5A7079, TEAL=0xFF126C79;
    static final int PAPER=0xFFEFF4F5, WHITE=0xFFFFFFFF, SOFT=0xFFDBEDEF;
    static final int OVERLAY=0xF2183740;
    static int dp(Context c,float value) {
        return Math.round(value*c.getResources().getDisplayMetrics().density);
    }
    static GradientDrawable surface(Context c,int color,int radius) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color);
        d.setCornerRadius(dp(c,radius)); return d;
    }
    static RippleDrawable interactive(Context c,int color,int radius,boolean light) {
        return new RippleDrawable(ColorStateList.valueOf(light ? 0x35FFFFFF : 0x26126C79),
            surface(c,color,radius),surface(c,WHITE,radius));
    }
}
