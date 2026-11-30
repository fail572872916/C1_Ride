package cn.c1ride.app;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.*;
import android.widget.*;
import static cn.c1ride.app.RideStyle.*;

final class RideOverlay {
    private final Context context;
    private final WindowManager manager;
    private final Runnable closed;
    private DragLayout root;
    private TextView rpm, watts, heart, time;
    private ImageButton close;
    private int statusIcon;
    private int fields=15;
    private boolean locked;
    private WindowManager.LayoutParams params;

    /** Wrap whole readings on narrow screens instead of shrinking or clipping their text. */
    private final class DragLayout extends ViewGroup {
        DragLayout() { super(RideOverlay.this.context); }
        @Override public boolean performClick() { super.performClick(); return true; }
        @Override protected void onMeasure(int widthSpec,int heightSpec) {
            int maximum=Math.min(MeasureSpec.getSize(widthSpec),maximumWidth());
            int available=Math.max(dp(48),maximum-getPaddingLeft()-getPaddingRight()-dp(56));
            int rowWidth=0, rowHeight=0, widest=0, totalHeight=0;
            close.measure(MeasureSpec.makeMeasureSpec(dp(48),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(dp(48),MeasureSpec.EXACTLY));
            for (int i=0;i<getChildCount()-1;i++) {
                View child=getChildAt(i);
                if (child.getVisibility()==GONE) continue;
                child.measure(MeasureSpec.makeMeasureSpec(available,MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
                if (rowWidth>0 && rowWidth+child.getMeasuredWidth()>available) {
                    widest=Math.max(widest,rowWidth); totalHeight+=rowHeight; rowWidth=0; rowHeight=0;
                }
                rowWidth+=child.getMeasuredWidth(); rowHeight=Math.max(rowHeight,child.getMeasuredHeight());
            }
            widest=Math.max(widest,rowWidth); totalHeight+=rowHeight;
            setMeasuredDimension(resolveSize(widest+dp(56)+getPaddingLeft()+getPaddingRight(),widthSpec),
                resolveSize(Math.max(dp(48),totalHeight)+getPaddingTop()+getPaddingBottom(),heightSpec));
        }
        @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom) {
            int edge=getWidth()-getPaddingRight()-dp(56), x=getPaddingLeft(), y=getPaddingTop(), rowHeight=0;
            for (int i=0;i<getChildCount()-1;i++) {
                View child=getChildAt(i);
                if (child.getVisibility()==GONE) continue;
                int width=child.getMeasuredWidth(), height=child.getMeasuredHeight();
                if (x>getPaddingLeft() && x+width>edge) { x=getPaddingLeft(); y+=rowHeight; rowHeight=0; }
                child.layout(x,y,x+width,y+height); x+=width; rowHeight=Math.max(rowHeight,height);
            }
            int closeX=getWidth()-getPaddingRight()-dp(48), closeY=(getHeight()-dp(48))/2;
            close.layout(closeX,closeY,closeX+dp(48),closeY+dp(48));
        }
    }
    RideOverlay(Context context,Runnable closed) {
        this.context=context; this.closed=closed; manager=context.getSystemService(WindowManager.class);
    }
    private int dp(float n) { return RideStyle.dp(context,n); }
    private int maximumWidth() { return context.getResources().getDisplayMetrics().widthPixels-dp(16); }
    boolean shown() { return root!=null; }
    boolean show() {
        if (shown()) return true;
        if (!Settings.canDrawOverlays(context)) return false;
        SharedPreferences prefs=context.getSharedPreferences("overlay",0);
        fields=prefs.getInt("fields",15)&15; if (fields==0) fields=15;
        locked=prefs.getBoolean("locked",false);
        int opacity=Math.max(75,Math.min(100,prefs.getInt("opacity",95)));
        root=new DragLayout(); root.setPadding(dp(4),0,0,0);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        root.setBackground(RideStyle.interactive(context,(Math.round(opacity*255f/100)<<24)|(PAPER&0xFFFFFF),24,true));
        rpm=metric("rpm","999"); watts=metric("W","999"); heart=metric("bpm","199");
        heart.setVisibility(View.GONE);
        time=metric("","00:00:00"); time.setTextSize(14);
        time.setMinimumWidth(Math.round(time.getPaint().measureText("00:00:00"))+dp(36));
        if ((fields&8)==0) time.setMinimumWidth(dp(48));
        time.setText("00:00"); time.setTextDirection(View.TEXT_DIRECTION_LTR);
        setStatus(R.drawable.ic_overlay_idle);
        close=new ImageButton(context); close.setImageResource(R.drawable.ic_overlay_close);
        close.setPadding(dp(14),dp(14),dp(14),dp(14));
        close.setContentDescription("隐藏骑行悬浮条"); close.setTooltipText("隐藏悬浮条");
        close.setBackground(RideStyle.interactive(context,Color.TRANSPARENT,24,true));
        root.addView(close);
        close.setOnClickListener(v -> { hide(); closed.run(); });
        measure();
        params=new WindowManager.LayoutParams(root.getMeasuredWidth(),WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.TOP | Gravity.START;
        params.x=prefs.getInt("x",dp(8)); params.y=prefs.getInt("y",dp(100)); clamp();
        View.OnTouchListener drag=new View.OnTouchListener() {
            float downX,downY;
            int x,y;
            boolean moved;
            @Override public boolean onTouch(View v,MotionEvent e) {
                if (root==null) return false;
                if (e.getAction()==MotionEvent.ACTION_DOWN) {
                    downX=e.getRawX(); downY=e.getRawY(); x=params.x; y=params.y; moved=false;
                    v.setPressed(true); return true;
                }
                if (e.getAction()==MotionEvent.ACTION_MOVE) {
                    float dx=e.getRawX()-downX, dy=e.getRawY()-downY;
                    moved|=Math.abs(dx)+Math.abs(dy)>dp(8);
                    if (moved) {
                        v.setPressed(false);
                        if (!locked) { params.x=x+(int)dx; params.y=y+(int)dy; clamp(); updateWindow(); }
                    }
                    return true;
                }
                if (e.getAction()==MotionEvent.ACTION_UP) {
                    v.setPressed(false); prefs.edit().putInt("x",params.x).putInt("y",params.y).apply();
                    if (!moved) v.performClick(); return true;
                }
                if (e.getAction()==MotionEvent.ACTION_CANCEL) { v.setPressed(false); return true; }
                return true;
            }
        };
        View.OnClickListener open=v -> context.startActivity(new Intent(context,MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        root.setOnClickListener(open); root.setOnTouchListener(drag);
        for (int i=0;i<root.getChildCount()-1;i++) {
            root.getChildAt(i).setOnClickListener(open); root.getChildAt(i).setOnTouchListener(drag);
        }
        try {
            manager.addView(root,params);
            RideLog.event("C1Overlay","shown fields="+fields+" locked="+locked); return true;
        } catch (RuntimeException error) {
            RideLog.warning("C1Overlay","show_failed",error); root=null; statusIcon=0; return false;
        }
    }
    private TextView metric(String unit,String reserve) {
        TextView value=new TextView(context); value.setTextSize(18); value.setTextColor(INK);
        value.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        value.setFontFeatureSettings("tnum"); value.setSingleLine(true); value.setGravity(Gravity.CENTER);
        value.setPadding(dp(8),dp(6),dp(8),dp(6)); value.setMinimumHeight(dp(48));
        value.setMinimumWidth(Math.max(dp(48),Math.round(android.text.Layout.getDesiredWidth(
            reading(reserve,unit),value.getPaint()))+dp(16)));
        value.setBackground(RideStyle.interactive(context,Color.TRANSPARENT,24,true));
        value.setText(reading("—",unit)); root.addView(value); return value;
    }
    private CharSequence reading(String value,String unit) {
        if (unit.isEmpty()) return value;
        SpannableString text=new SpannableString(value+" "+unit); int start=value.length()+1;
        text.setSpan(new RelativeSizeSpan(2f/3f),start,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new ForegroundColorSpan(MUTED),start,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }
    private void setStatus(int icon) {
        if (statusIcon==icon) return;
        statusIcon=icon; Drawable drawable=context.getDrawable(icon);
        if (drawable!=null) drawable.setBounds(0,0,dp(12),dp(12));
        time.setCompoundDrawables(drawable,null,null,null); time.setCompoundDrawablePadding(dp(6));
    }
    private void measure() {
        root.measure(View.MeasureSpec.makeMeasureSpec(maximumWidth(),View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    }
    private void updateWindow() {
        try { manager.updateViewLayout(root,params); } catch (IllegalArgumentException ignored) {}
    }
    private void clamp() {
        android.util.DisplayMetrics d=context.getResources().getDisplayMetrics();
        params.x=Math.max(0,Math.min(params.x,Math.max(0,d.widthPixels-params.width)));
        params.y=Math.max(0,Math.min(params.y,Math.max(0,d.heightPixels-root.getMeasuredHeight()-dp(24))));
    }
    void update(RideService.Snapshot s) {
        if (!shown()) return;
        rpm.setText(reading(value(s.cadence),"rpm")); watts.setText(reading(value(s.power),"W"));
        heart.setText(reading(value(s.heart),"bpm"));
        boolean showHeart=s.heart>=0 || (s.heartStatus!=null
            && (s.heartStatus.startsWith("已连接") || s.heartStatus.equals("心率数据已超时")));
        rpm.setVisibility((fields&1)!=0 ? View.VISIBLE : View.GONE);
        watts.setVisibility((fields&2)!=0 ? View.VISIBLE : View.GONE);
        heart.setVisibility(showHeart && (fields&4)!=0 ? View.VISIBLE : View.GONE);
        time.setText((fields&8)!=0 ? RideService.duration(s.elapsedMs) : "");
        String state=s.recording ? "记录中" : s.hasRide ? "已暂停" : "未开始";
        setStatus(s.recording ? R.drawable.ic_overlay_record : s.hasRide ? R.drawable.ic_overlay_pause : R.drawable.ic_overlay_idle);
        rpm.setContentDescription("踏频 "+value(s.cadence)+" 转每分钟，点击返回骑行");
        watts.setContentDescription("功率 "+value(s.power)+" 瓦，点击返回骑行");
        heart.setContentDescription("心率 "+value(s.heart)+" 次每分钟，点击返回骑行");
        time.setContentDescription("骑行用时 "+RideService.duration(s.elapsedMs)+"，"+state+"，点击返回骑行");
        time.setTooltipText(state+" · "+RideService.duration(s.elapsedMs));
        int oldWidth=params.width, oldHeight=root.getMeasuredHeight(), oldX=params.x, oldY=params.y;
        measure(); params.width=root.getMeasuredWidth(); clamp();
        if (oldWidth!=params.width || oldHeight!=root.getMeasuredHeight() || oldX!=params.x || oldY!=params.y)
            updateWindow();
    }
    private String value(int n) { return n<0 ? "—" : Integer.toString(n); }
    void hide() {
        if (root==null) return;
        RideLog.event("C1Overlay","hidden");
        try { manager.removeView(root); } catch (IllegalArgumentException ignored) {}
        root=null; statusIcon=0;
    }
}
