package cn.c1ride.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.View;
import android.view.Gravity;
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
            new int[]{MUTED,primary ? BUTTON_INK : INK}));
        b.setMinHeight(dp(c,48)); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(c,12),dp(c,10),dp(c,12),dp(c,10)); b.setBackgroundTintList(null);
        b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x2698C3FA),
            outlined(c,primary ? ACTION : WHITE,10),surface(c,INK,10)));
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
    static LinearLayout card(Context c) {
        LinearLayout l=column(c); l.setPadding(dp(c,18),dp(c,18),dp(c,18),dp(c,18));
        l.setBackground(outlined(c,WHITE,16)); return l;
    }
    static void line(LinearLayout parent) {
        View line=new View(parent.getContext()); line.setBackgroundColor(LINE);
        parent.addView(line,new LinearLayout.LayoutParams(-1,dp(parent.getContext(),1)));
    }
    static TextView heading(Context c,String title,int size) {
        TextView t=text(c,title,size,INK); t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL)); return t;
    }
    static boolean stacked(Context c) {
        return c.getResources().getConfiguration().fontScale>=1.6f
            && c.getResources().getConfiguration().screenWidthDp<840;
    }
    static void pair(LinearLayout row,View first,View second) {
        Context c=row.getContext(); boolean vertical=row.getOrientation()==LinearLayout.VERTICAL;
        row.addView(first,new LinearLayout.LayoutParams(vertical ? -1 : 0,-2,vertical ? 0 : 1));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(vertical ? -1 : 0,-2,vertical ? 0 : 1);
        if (vertical) p.topMargin=dp(c,8); else p.setMarginStart(dp(c,8)); row.addView(second,p);
    }
    static LinearLayout actions(Context c) {
        LinearLayout row=new LinearLayout(c); if (stacked(c)) row.setOrientation(LinearLayout.VERTICAL); return row;
    }
    static LinearLayout entry(Context c,int icon,String title,String hint,Runnable action) {
        LinearLayout row=new LinearLayout(c); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c,64)); row.setPadding(dp(c,12),dp(c,12),dp(c,12),dp(c,12));
        row.setBackground(interactive(c,android.graphics.Color.TRANSPARENT,10,true));
        ImageView mark=new ImageView(c); mark.setImageDrawable(new RideIcon(c,icon,TEAL));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(c,24),dp(c,24)); ip.setMarginEnd(dp(c,16)); row.addView(mark,ip);
        LinearLayout words=column(c); words.addView(heading(c,title,15));
        if (hint!=null && !hint.isEmpty()) { TextView h=text(c,hint,12,MUTED); h.setPadding(0,dp(c,4),0,0); words.addView(h); }
        row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        ImageView arrow=new ImageView(c); arrow.setImageDrawable(new RideIcon(c,RideIcon.NEXT,MUTED));
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(arrow,new LinearLayout.LayoutParams(dp(c,18),dp(c,18)));
        row.setFocusable(true); row.setOnClickListener(v -> action.run());
        return row;
    }
}
