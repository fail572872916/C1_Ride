package cn.c1ride.app.core;

/** User-defined time and rhythm cues. Effective ride time is supplied by RideJournal. */
public final class RideTargets {
    public static final String GOAL="已完成设定的骑行时长。";
    public static final String EASY="换成轻松节奏。", FAST="换成稍快节奏。";
    public static final class Config {
        public final int goalMinutes,easySeconds,fastSeconds;
        public final boolean intervals,sound;
        public Config(int goalMinutes,boolean intervals,int easySeconds,int fastSeconds,boolean sound) {
            if (goalMinutes<0 || goalMinutes>720 || easySeconds<15 || easySeconds>3600
                    || fastSeconds<15 || fastSeconds>3600) throw new IllegalArgumentException("Invalid target");
            this.goalMinutes=goalMinutes; this.intervals=intervals;
            this.easySeconds=easySeconds; this.fastSeconds=fastSeconds; this.sound=sound;
        }
        public long cycleMs() { return (easySeconds+fastSeconds)*1000L; }
        public boolean fast(long elapsed) { return elapsed%cycleMs()>=easySeconds*1000L; }
        public long phase(long elapsed) {
            return elapsed/cycleMs()*2+(fast(elapsed) ? 1 : 0);
        }
        public long phaseStart(long elapsed) {
            return elapsed/cycleMs()*cycleMs()+(fast(elapsed) ? easySeconds*1000L : 0);
        }
        public long phaseRemaining(long elapsed) {
            return phaseStart(elapsed)+(fast(elapsed) ? fastSeconds : easySeconds)*1000L-elapsed;
        }
    }
    private Config config=new Config(0,false,180,60,true);
    private long previousPhase;
    private boolean goalSeen;
    public Config config() { return config; }
    public void configure(Config value,long elapsed) {
        config=value; previousPhase=value.phase(elapsed);
        goalSeen=value.goalMinutes==0 || elapsed>=value.goalMinutes*60000L;
    }
    public void begin() { configure(config,0); }
    /** A delayed tick acknowledges missed slots without replaying old cues. */
    public String poll(boolean recording,long elapsed) {
        if (!recording) return null;
        String cue=null;
        long goal=config.goalMinutes*60000L;
        if (!goalSeen && elapsed>=goal) {
            goalSeen=true;
            if (elapsed-goal<=5000) cue=GOAL;
        }
        long phase=config.phase(elapsed);
        if (phase!=previousPhase) {
            previousPhase=phase;
            if (cue==null && config.intervals && elapsed-config.phaseStart(elapsed)<=5000)
                cue=config.fast(elapsed) ? FAST : EASY;
        }
        return cue;
    }
    public String status(long elapsed) {
        String goal=config.goalMinutes==0 ? "" : elapsed>=config.goalMinutes*60000L
            ? "时长目标已完成" : "目标 "+config.goalMinutes+" 分钟 · 还剩 "+SpeechPlan.duration(config.goalMinutes*60000L-elapsed);
        String phase=config.intervals ? (config.fast(elapsed) ? "稍快节奏" : "轻松节奏")
            +" · "+SpeechPlan.duration(config.phaseRemaining(elapsed))+"后切换" : "";
        return goal+(goal.isEmpty() || phase.isEmpty() ? "" : "\n")+phase;
    }
}
