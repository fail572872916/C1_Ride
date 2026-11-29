package cn.c1ride.app;

/** In-app video shares our UID, so lower only its player while TTS speaks. Main thread only. */
final class VideoDucking {
    interface Listener { void changed(boolean ducked); }
    private static Listener listener;
    private static boolean ducked;
    static void attach(Listener value) { listener=value; value.changed(ducked); }
    static void detach(Listener value) { if (listener==value) listener=null; }
    static void set(boolean value) { ducked=value; if (listener!=null) listener.changed(value); }
}
