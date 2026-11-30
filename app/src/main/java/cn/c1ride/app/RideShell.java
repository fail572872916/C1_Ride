package cn.c1ride.app;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import androidx.core.view.*;
import java.util.function.IntConsumer;
import static cn.c1ride.app.RideStyle.*;
import static cn.c1ride.app.RideUi.*;

/** Shared native navigation: a rail on wide screens and four bottom destinations on phones. */
final class RideShell {
    final LinearLayout body,header,main;
    final ScrollView scroll;
    final boolean wide;
    private final Activity activity;
    private final LinearLayout root;
    RideShell(Activity a,int selected,String title,String subtitle,IntConsumer navigate) {
        activity=a;
        WindowCompat.setDecorFitsSystemWindows(a.getWindow(),false);
        WindowInsetsControllerCompat controller=WindowCompat.getInsetsController(a.getWindow(),a.getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false); controller.setAppearanceLightNavigationBars(false);
        wide=a.getResources().getConfiguration().screenWidthDp>=840;
        root=column(a); root.setBackgroundColor(PAPER);
        ViewCompat.setOnApplyWindowInsetsListener(root,(v,insets) -> {
            androidx.core.graphics.Insets bars=insets.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom); return insets;
        });
        LinearLayout frame=new LinearLayout(a); root.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
        if (wide) frame.addView(navigation(selected,true,navigate),new LinearLayout.LayoutParams(dp(a,80),-1));
        main=column(a); frame.addView(main,new LinearLayout.LayoutParams(0,-1,1));
        header=new LinearLayout(a); header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(a,wide ? 26 : 20),dp(a,14),dp(a,wide ? 26 : 20),dp(a,14));
        header.setBackgroundColor(0xFF152237);
        LinearLayout titles=column(a); TextView heading=heading(a,title,22); titles.addView(heading);
        if (subtitle!=null) { TextView sub=text(a,subtitle,12,MUTED); sub.setPadding(0,dp(a,3),0,0); titles.addView(sub); }
        header.addView(titles,new LinearLayout.LayoutParams(0,-2,1)); main.addView(header); line(main);
        scroll=new ScrollView(a); scroll.setFillViewport(true); scroll.setClipToPadding(false);
        main.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        FrameLayout center=new FrameLayout(a); scroll.addView(center);
        body=column(a); int gutter=wide ? 26 : 20;
        body.setPadding(dp(a,gutter),dp(a,22),dp(a,gutter),dp(a,24));
        FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        if (a.getResources().getConfiguration().screenWidthDp>1360) bp.width=dp(a,1280);
        center.addView(body,bp);
        if (!wide) root.addView(navigation(selected,false,navigate),new LinearLayout.LayoutParams(-1,-2));
        a.setContentView(root);
    }
    void dock(View view) {
        if (activity.getResources().getConfiguration().screenHeightDp<500) {
            space(body,18); body.addView(view,new LinearLayout.LayoutParams(-1,-2));
        } else { line(main); main.addView(view,new LinearLayout.LayoutParams(-1,-2)); }
    }
    private LinearLayout navigation(int selected,boolean rail,IntConsumer navigate) {
        LinearLayout nav=new LinearLayout(activity); nav.setBackgroundColor(WHITE);
        if (rail) { nav.setOrientation(LinearLayout.VERTICAL); nav.setGravity(Gravity.CENTER_HORIZONTAL); nav.setPadding(dp(activity,8),dp(activity,20),dp(activity,8),dp(activity,12));
            TextView logo=text(activity,"C1",23,SILVER); logo.setTypeface(Typeface.DEFAULT,Typeface.BOLD); logo.setGravity(Gravity.CENTER);
            nav.addView(logo,new LinearLayout.LayoutParams(-1,dp(activity,70))); space(nav,26); }
        String[] labels={"骑行","观影","记录","设置"};
        for (int i=0;i<labels.length;i++) {
            final int page=i;
            LinearLayout item=column(activity); item.setGravity(Gravity.CENTER); item.setPadding(dp(activity,4),dp(activity,10),dp(activity,4),dp(activity,10));
            item.setMinimumHeight(dp(activity,rail ? 76 : 64));
            item.setBackground(interactive(activity,i==selected ? SOFT : WHITE,12,true));
            ImageView mark=new ImageView(activity); mark.setImageDrawable(new RideIcon(activity,i,i==selected ? TEAL : MUTED));
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            item.addView(mark,new LinearLayout.LayoutParams(dp(activity,22),dp(activity,22)));
            TextView label=text(activity,labels[i],11,i==selected ? TEAL : MUTED); label.setGravity(Gravity.CENTER); label.setPadding(0,dp(activity,5),0,0); item.addView(label);
            item.setSelected(i==selected); item.setContentDescription(labels[i]+(i==selected ? "，当前页" : ""));
            item.setFocusable(true); item.setOnClickListener(v -> navigate.accept(page));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(rail ? -1 : 0,-2,rail ? 0 : 1);
            if (rail) p.bottomMargin=dp(activity,12); nav.addView(item,p);
        }
        return nav;
    }
}
