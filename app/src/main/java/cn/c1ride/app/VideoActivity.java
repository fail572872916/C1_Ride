package cn.c1ride.app;

import android.app.Activity;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.*;
import android.widget.*;

/** Local file playback through a user-granted document URI, no storage-wide access. */
public final class VideoActivity extends Activity {
    private VideoView video;
    private MediaPlayer player;
    private boolean ducked;
    private final VideoDucking.Listener audioLevel=value -> {
        ducked=value;
        if (player!=null) {
            try {
                player.setVolume(value ? .22f : 1f,value ? .22f : 1f);
                Log.i("C1Video","speechDuck="+value+" videoPositionMs="+player.getCurrentPosition());
            }
            catch (IllegalStateException ignored) {}
        }
    };
    private int position;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        FrameLayout frame=new FrameLayout(this); frame.setBackgroundColor(Color.BLACK);
        video=new VideoView(this);
        frame.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        setContentView(frame);
        MediaController controls=new MediaController(this); controls.setAnchorView(video);
        video.setMediaController(controls);
        Uri uri=getIntent().getData();
        if (uri==null || !"content".equals(uri.getScheme())) { finish(); return; }
        position=state==null ? 0 : state.getInt("position",0);
        VideoDucking.attach(audioLevel);
        video.setOnPreparedListener(prepared -> {
            RideLog.event("C1Video","prepared");
            player=prepared; audioLevel.changed(ducked); video.seekTo(position); video.start();
        });
        video.setOnErrorListener((player,what,extra) -> {
            RideLog.event("C1Video","playback_failed what="+what+" extra="+extra);
            Toast.makeText(this,"无法播放此文件，请尝试系统视频播放器",Toast.LENGTH_LONG).show();
            finish(); return true;
        });
        try { video.setVideoURI(uri); }
        catch (SecurityException error) { RideLog.warning("C1Video","video_permission_denied",error); finish(); }
    }
    @Override public void onSaveInstanceState(Bundle out) {
        out.putInt("position",video.getCurrentPosition()); super.onSaveInstanceState(out);
    }
    @Override public void onPause() {
        position=video.getCurrentPosition(); video.pause(); super.onPause();
    }
    @Override public void onResume() {
        super.onResume();
        if (video!=null && position>0) { video.seekTo(position); video.start(); }
    }
    @Override public void onDestroy() {
        VideoDucking.detach(audioLevel); player=null; video.stopPlayback(); super.onDestroy();
    }
}
