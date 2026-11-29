package cn.c1ride.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.View;
import android.widget.*;
import static cn.c1ride.app.RideStyle.*;

/** Small native-view helpers shared by settings and history. */
final class RideUi {
    private RideUi() {}
    static LinearLayout column(Context c) {
        LinearLayout l=new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    static TextView text(Context c,String words,int size,int color) {
        TextView t=new TextView(c); t.setText(words); t.setTextSize(size); t.setTextColor(color);
        t.setFontFeatureSettings("tnum"); return t;
    }
    static Button button(Context c,String words,boolean primary,Runnable action) {
        Button b=new Button(c); b.setText(words); b.setAllCaps(false); b.setTextSize(15);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},
            new int[]{MUTED,primary ? WHITE : TEAL}));
        b.setMinHeight(dp(c,48)); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(c,12),dp(c,10),dp(c,12),dp(c,10)); b.setBackgroundTintList(null);
        b.setBackground(RideStyle.interactive(c,primary ? TEAL : SOFT,12,primary));
        b.setStateListAnimator(null); b.setOnClickListener(v -> action.run()); return b;
    }
    static void space(LinearLayout parent,int height) {
        parent.addView(new View(parent.getContext()),new LinearLayout.LayoutParams(1,dp(parent.getContext(),height)));
    }
    static CheckBox check(LinearLayout parent,String words,boolean value) {
        CheckBox c=new CheckBox(parent.getContext()); c.setText(words); c.setTextSize(15); c.setTextColor(INK);
        c.setMinHeight(dp(c.getContext(),48)); c.setChecked(value); parent.addView(c); return c;
    }
    static LinearLayout panel(Context c) {
        LinearLayout l=column(c); l.setPadding(dp(c,24),dp(c,8),dp(c,24),dp(c,12)); return l;
    }
    static ScrollView scroll(Context c,LinearLayout panel) {
        ScrollView s=new ScrollView(c); s.addView(panel); return s;
    }
}
