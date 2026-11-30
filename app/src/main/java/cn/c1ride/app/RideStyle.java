package cn.c1ride.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.*;

/** Shared palette for the dashboard, controls and video overlay. */
final class RideStyle {
    static final int CANVAS=0xFF0B1220, PAPER=0xFF111B2B, WHITE=0xFF1B2B43, SOFT=0xFF293D5B;
    static final int INK=0xFFEDF3FF, MUTED=0xFFA9BAD2, TEAL=0xFF98C3FA;
    static final int LINE=0xFF354B68, STRONG=0xFF637D9F, ACTION=0xFFB8D2FA;
    static final int SILVER=0xFFD5E1F2, AMBER=0xFFE6C095, ROSE=0xFFEEABBB, BUTTON_INK=0xFF12233B;
    static final int OVERLAY=0xF2111B2B;
    static int dp(Context c,float value) {
        return Math.round(value*c.getResources().getDisplayMetrics().density);
    }
    static GradientDrawable surface(Context c,int color,int radius) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color);
        d.setCornerRadius(dp(c,radius)); return d;
    }
    static RippleDrawable interactive(Context c,int color,int radius,boolean light) {
        return new RippleDrawable(ColorStateList.valueOf(light ? 0x25EDF3FF : 0x2698C3FA),
            surface(c,color,radius),surface(c,WHITE,radius));
    }
    static GradientDrawable outlined(Context c,int color,int radius) {
        GradientDrawable d=surface(c,color,radius); d.setStroke(dp(c,1),LINE); return d;
    }
    static GradientDrawable cockpit(Context c) {
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xFF20334E,WHITE});
        d.setCornerRadius(dp(c,18)); d.setStroke(dp(c,1),STRONG); return d;
    }
    static int metricColor(int metric) { return metric==0 ? TEAL : metric==1 ? SILVER : ROSE; }
}
