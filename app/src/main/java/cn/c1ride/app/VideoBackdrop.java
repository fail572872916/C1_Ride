package cn.c1ride.app;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Decorative landscape for the video entry only; it never pretends to be playing media. */
final class VideoBackdrop extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path[] paths={new Path(),new Path(),new Path(),new Path()};
    private LinearGradient sky,shade;
    private static final int[] COLORS={0xFF617B96,0xFF394F6A,0xFF263D57,0xFF17283F};
    private static final float[][] RIDGES={{0,.51f,.1f,.36f,.2f,.48f,.32f,.26f,.43f,.47f,.54f,.35f,.66f,.52f,.78f,.36f,.88f,.49f,1,.3f},
        {0,.57f,.16f,.45f,.26f,.59f,.36f,.47f,.44f,.6f,.58f,.42f,.72f,.6f,.83f,.47f,1,.62f},
        {0,.69f,.14f,.61f,.29f,.68f,.42f,.6f,.51f,.69f,.67f,.65f,.79f,.59f,1,.74f},
        {0,.84f,.18f,.74f,.34f,.83f,.54f,.78f,.72f,.82f,1,.7f}};
    VideoBackdrop(Context c) { super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh) {
        super.onSizeChanged(w,h,oldw,oldh);
        sky=new LinearGradient(0,0,0,h,new int[]{0xFF83A8CC,0xFF5A718E,0xFF17263C},null,Shader.TileMode.CLAMP);
        shade=new LinearGradient(0,h*.4f,0,h,0x00111B2B,0xEE111B2B,Shader.TileMode.CLAMP);
        for (int j=0;j<RIDGES.length;j++) { Path path=paths[j]; path.rewind(); path.moveTo(0,h); float[] ridge=RIDGES[j];
            for (int i=0;i<ridge.length;i+=2) path.lineTo(w*ridge[i],h*ridge[i+1]); path.lineTo(w,h); path.close(); }
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c); float w=getWidth(),h=getHeight();
        p.setShader(sky);
        c.drawRect(0,0,w,h,p); p.setShader(null); p.setColor(0xFFD5D9D5); c.drawCircle(w*.7f,h*.26f,h*.07f,p);
        for (int j=0;j<paths.length;j++) { p.setColor(COLORS[j]); c.drawPath(paths[j],p); }
        p.setShader(shade); c.drawRect(0,0,w,h,p); p.setShader(null);
    }
}
