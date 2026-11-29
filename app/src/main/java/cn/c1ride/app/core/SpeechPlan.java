package cn.c1ride.app.core;

/** Wording and timing shared by live speech and JVM tests. Missing values stay missing. */
public final class SpeechPlan {
    public static final int CADENCE=1, POWER=2, HEART=4, ALL=7;
    private SpeechPlan() {}

    public static String summary(long elapsedMs, boolean hasRide, boolean recording,
                                 int cadence, int power, int heart, int fields) {
        StringBuilder words=new StringBuilder();
        if (hasRide || elapsedMs>0) {
            if (hasRide && !recording) words.append("骑行已暂停。");
            words.append("骑行用时").append(duration(elapsedMs)).append("。");
        } else words.append("尚未开始骑行。");
        boolean available=false;
        if ((fields&CADENCE)!=0 && cadence>=0) {
            words.append("踏频每分钟").append(cadence).append("转。"); available=true;
        }
        if ((fields&POWER)!=0 && power>=0) {
            words.append("功率").append(power).append("瓦。"); available=true;
        }
        if ((fields&HEART)!=0 && heart>0) {
            words.append("心率每分钟").append(heart).append("次。"); available=true;
        }
        if (!available && (fields&ALL)!=0) words.append("等待有效骑行数据。");
        return words.toString();
    }
    public static String duration(long millis) {
        long seconds=Math.max(0,millis/1000), hours=seconds/3600, minutes=seconds/60%60;
        StringBuilder words=new StringBuilder();
        if (hours>0) words.append(hours).append("小时");
        if (minutes>0) words.append(minutes).append("分");
        if (seconds%60>0 || words.length()==0) words.append(seconds%60).append("秒");
        return words.toString();
    }
    public static int validInterval(int seconds) {
        return seconds==30 || seconds==60 || seconds==180 || seconds==300 ? seconds : 60;
    }
    /** Less wording, same units and missing-value rules. Exact sentences can be reused offline. */
    public static String concise(long elapsedMs,boolean hasRide,boolean recording,
                                 int cadence,int power,int heart,int fields) {
        StringBuilder words=new StringBuilder();
        if (hasRide && !recording) words.append("已暂停。");
        words.append(hasRide || elapsedMs>0 ? "用时"+duration(elapsedMs)+"。" : "尚未开骑。");
        boolean available=false;
        if ((fields&CADENCE)!=0 && cadence>=0) { words.append("踏频").append(cadence).append("转每分。"); available=true; }
        if ((fields&POWER)!=0 && power>=0) { words.append("功率").append(power).append("瓦。"); available=true; }
        if ((fields&HEART)!=0 && heart>0) { words.append("心率").append(heart).append("次每分。"); available=true; }
        if (!available && (fields&ALL)!=0) words.append("等待读数。");
        return words.toString();
    }
    public static final class Schedule {
        private long next;
        private int interval=60;
        public void reset(long elapsedMs, int seconds) {
            interval=validInterval(seconds); next=elapsedMs+interval*1000L;
        }
        /** Use active ride time, so a pause neither speaks nor consumes the countdown. */
        public boolean due(boolean enabled, boolean recording, long elapsedMs) {
            if (!enabled || !recording || elapsedMs<next) return false;
            next=elapsedMs+interval*1000L; // skip missed slots rather than queue a backlog
            return true;
        }
    }
}
