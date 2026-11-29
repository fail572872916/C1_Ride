package cn.c1ride.app;

import android.util.Log;

/** Low-volume operational events. Never pass identities, paths, URIs or ride readings. */
final class RideLog {
    private RideLog() {}

    static void event(String tag,String event) { Log.i(tag,event); }

    // Exception messages and stacks can contain provider URIs and private file paths.
    static void warning(String tag,String event,Throwable error) {
        Log.w(tag,event+" error="+error.getClass().getSimpleName());
    }
}
