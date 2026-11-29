package cn.c1ride.app;

import android.content.*;
import android.media.*;
import android.os.*;
import android.speech.tts.*;
import android.util.Log;
import cn.c1ride.app.core.SpeechPlan;
import cn.c1ride.app.core.RideTargets;
import java.util.*;
import java.util.function.Supplier;

/** Offline Chinese TTS, one utterance at a time. Never changes system volume or engine settings. */
final class RideAnnouncer implements AutoCloseable {
    static final String[] VOICE_NAMES={"柔和女声 01 · 离线","中文女声 02 · 离线","中文女声 03 · 离线","系统离线中文"};
    static final String PREVIEW="放松肩膀，享受骑行。";
    private final Context context;
    private final SharedPreferences prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable changed;
    private final Supplier<RideService.Snapshot> reading;
    private final AudioManager audio;
    private final AudioAttributes attributes=new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private final AudioFocusRequest focus;
    private final SpeechPlan.Schedule schedule=new SpeechPlan.Schedule();
    private final Set<String> attempted=new HashSet<>();
    private final ArrayDeque<String> alternatives=new ArrayDeque<>();
    private TextToSpeech tts;
    private NaturalVoice natural;
    private boolean enabled, ready, loading, closed, pendingManual, pendingPreview, focusHeld, systemFallback;
    private int interval, fields, generation, voiceChoice, speedPercent;
    private long sequence;
    private boolean concise;
    private boolean warmCues, cueActive;
    private String utterance, status="点“立即播报”可检查中文语音", lastSpeech="";
    private Runnable initTimeout, speechTimeout;

    RideAnnouncer(Context c, Runnable changed, Supplier<RideService.Snapshot> reading) {
        context=c.getApplicationContext(); this.changed=changed; this.reading=reading;
        prefs=context.getSharedPreferences("voice",0);
        enabled=prefs.getBoolean("enabled",false);
        interval=SpeechPlan.validInterval(prefs.getInt("interval",60));
        fields=prefs.getInt("fields",SpeechPlan.ALL)&SpeechPlan.ALL;
        concise=prefs.getBoolean("concise",true);
        voiceChoice=prefs.getInt("sound",0);
        if (voiceChoice<0 || voiceChoice>=VOICE_NAMES.length) voiceChoice=0;
        speedPercent=prefs.getInt("speed",95);
        if (speedPercent!=85 && speedPercent!=95 && speedPercent!=105) speedPercent=95;
        audio=context.getSystemService(AudioManager.class);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes).setAcceptsDelayedFocusGain(false)
            .setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(change -> {
                if (change<0 && utterance!=null) {
                    stopSpeech(); status="音频被其他应用占用，已停止本次播报"; notifyChanged();
                }
            },handler).build();
        schedule.reset(0,interval);
        if (enabled) handler.post(this::prepare);
    }
    boolean enabled() { return enabled; }
    boolean ready() { return ready; }
    boolean speaking() { return utterance!=null; }
    int interval() { return interval; }
    int fields() { return fields; }
    boolean concise() { return concise; }
    void configureConcise(boolean value) {
        concise=value; prefs.edit().putBoolean("concise",value).apply(); notifyChanged();
    }
    String status() { return status; }
    String lastSpeech() { return lastSpeech; }
    int voiceChoice() { return voiceChoice; }
    int speedPercent() { return speedPercent; }
    String voiceName() { return systemFallback ? "系统离线中文（女声暂不可用）" : VOICE_NAMES[voiceChoice]; }
    private String readyStatus() { return voiceName()+"已就绪"; }
    void configureSound(int choice,int speed) {
        if (closed || choice<0 || choice>=VOICE_NAMES.length || (speed!=85 && speed!=95 && speed!=105)) return;
        boolean changedBackend=(choice==3)!=(voiceChoice==3);
        pendingManual=false; stopSpeech();
        voiceChoice=choice; speedPercent=speed;
        prefs.edit().putInt("sound",choice).putInt("speed",speed).apply();
        if (tts!=null) tts.setSpeechRate(speedPercent/100f);
        if (changedBackend || systemFallback || !ready) reload();
        else { status=readyStatus(); notifyChanged(); if (warmCues) prepareCues(); }
    }
    void configure(boolean value,int seconds,int mask,long elapsedMs) {
        boolean timingChanged=enabled!=value || interval!=SpeechPlan.validInterval(seconds);
        enabled=value; interval=SpeechPlan.validInterval(seconds); fields=mask&SpeechPlan.ALL;
        prefs.edit().putBoolean("enabled",enabled).putInt("interval",interval).putInt("fields",fields).apply();
        if (timingChanged) schedule.reset(elapsedMs,interval);
        if (enabled) prepare();
        else { pendingManual=false; stopSpeech(); }
        notifyChanged();
    }
    void beginRide() { schedule.reset(0,interval); event("开始骑行。"); }
    void tick(RideService.Snapshot s) {
        if (schedule.due(enabled,s.recording,s.elapsedMs) && ready && !speaking())
            say(summary(s),false,android.os.SystemClock.elapsedRealtime()+10000);
    }
    void event(String words) {
        cancelCue();
        if (enabled) { stopSpeech(); if (ready) say(words,true); }
    }
    void cancelCue() { if (cueActive) stopSpeech(); }
    void setTargetCues(boolean value) {
        warmCues=value;
        if (value) prepareCues();
        else { cancelCue(); if (natural!=null && !speaking()) natural.stop(); }
    }
    void prepareCues() {
        warmCues=true; prepare();
        if (ready && natural!=null && !systemFallback && voiceChoice<3)
            natural.warm(new String[]{RideTargets.EASY,RideTargets.FAST,RideTargets.GOAL},voiceChoice+3,speedPercent/100f);
    }
    /** Target cues have their own opt-in. Expire while synthesizing rather than speak an old phase. */
    void cue(String words,long ttlMs) {
        if (closed || !ready) { prepare(); return; }
        say(words,true,android.os.SystemClock.elapsedRealtime()+ttlMs);
        cueActive=utterance!=null;
    }
    void speakNow() {
        if (closed) return;
        pendingPreview=false;
        if (ready) say(summary(reading.get()),true);
        else { pendingManual=true; prepare(); }
    }
    void preview() {
        if (closed) return;
        pendingPreview=true;
        if (ready) say(PREVIEW,true);
        else { pendingManual=true; prepare(); }
    }
    void stop() {
        pendingManual=false;
        if (utterance!=null) Log.i("C1Voice","utterance cancelled "+utterance);
        stopSpeech(); notifyChanged();
    }
    void reload() {
        if (closed) return;
        pendingManual=false; stopSpeech(); ++generation; handler.removeCallbacksAndMessages(null);
        if (tts!=null) { tts.shutdown(); tts=null; }
        if (natural!=null) { natural.close(); natural=null; }
        ready=false; loading=false; prepare();
    }
    private String summary(RideService.Snapshot s) {
        return concise ? SpeechPlan.concise(s.elapsedMs,s.hasRide,s.recording,s.cadence,s.power,s.heart,fields)
            : SpeechPlan.summary(s.elapsedMs,s.hasRide,s.recording,s.cadence,s.power,s.heart,fields);
    }
    void prepare() {
        if (closed || ready || loading) return;
        attempted.clear(); alternatives.clear(); systemFallback=false;
        if (voiceChoice==3) { initialize(null); return; }
        loading=true; status="正在准备离线女声…";
        int request=++generation;
        natural=new NaturalVoice(context);
        initTimeout=() -> {
            if (closed || request!=generation || !loading) return;
            natural.close(); natural=null; systemFallback=true; initialize(null);
        };
        handler.postDelayed(initTimeout,45000);
        natural.prepare(success -> {
            if (closed || request!=generation) return;
            handler.removeCallbacks(initTimeout);
            if (success) {
                ready=true; loading=false; status=readyStatus(); notifyChanged();
                if (pendingManual) { pendingManual=false; say(pendingPreview ? PREVIEW : summary(reading.get()),true); }
                else if (warmCues) prepareCues();
            } else {
                natural.close(); natural=null; systemFallback=true;
                initialize(null);
            }
        });
        notifyChanged();
    }
    private void initialize(String engine) {
        if (closed) return;
        if (tts!=null) { tts.shutdown(); tts=null; }
        loading=true; ready=false; status="正在准备中文离线语音…";
        int request=++generation;
        if (engine!=null) attempted.add(engine);
        try {
            tts=new TextToSpeech(context,result -> handler.post(() -> initialized(request,result)),engine);
            initTimeout=() -> { if (request==generation && loading) nextEngine(); };
            handler.postDelayed(initTimeout,10000);
        } catch (RuntimeException error) {
            handler.post(() -> { if (!closed && request==generation && loading) nextEngine(); });
        }
        notifyChanged();
    }
    private void initialized(int request,int result) {
        if (closed || request!=generation || !loading) return;
        if (initTimeout!=null) handler.removeCallbacks(initTimeout);
        if (tts==null) { nextEngine(); return; }
        String defaultEngine=tts.getDefaultEngine();
        if (defaultEngine!=null) attempted.add(defaultEngine);
        for (TextToSpeech.EngineInfo info:tts.getEngines())
            if (!attempted.contains(info.name) && !alternatives.contains(info.name)) alternatives.add(info.name);
        try {
            if (result==TextToSpeech.SUCCESS) {
                List<Voice> voices=new ArrayList<>();
                Set<Voice> found=tts.getVoices();
                if (found!=null) for (Voice voice:found) {
                    String language=voice.getLocale().getLanguage();
                    Set<String> features=voice.getFeatures();
                    if (("zh".equals(language) || "cmn".equals(language)) && !voice.isNetworkConnectionRequired()
                            && (features==null || !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)))
                        voices.add(voice);
                }
                voices.sort(Comparator.comparingInt((Voice v) -> "CN".equals(v.getLocale().getCountry()) ? 0 : 1)
                    .thenComparing(Comparator.comparingInt(Voice::getQuality).reversed()).thenComparing(Voice::getName));
                for (Voice voice:voices) {
                    if (tts.setVoice(voice)!=TextToSpeech.SUCCESS) continue;
                    tts.setAudioAttributes(attributes); tts.setSpeechRate(speedPercent/100f);
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override public void onStart(String id) { handler.post(() -> started(request,id)); }
                        @Override public void onDone(String id) { handler.post(() -> finished(request,id,false)); }
                        @Override public void onError(String id) { handler.post(() -> finished(request,id,true)); }
                        @Override public void onError(String id,int code) { onError(id); }
                        @Override public void onStop(String id,boolean interrupted) {
                            handler.post(() -> finished(request,id,false));
                        }
                    });
                    ready=true; loading=false; status=readyStatus();
                    Log.i("C1Voice","ready voice="+voice.getName()+" locale="+voice.getLocale());
                    notifyChanged();
                    if (pendingManual) { pendingManual=false; say(pendingPreview ? PREVIEW : summary(reading.get()),true); }
                    return;
                }
            }
        } catch (RuntimeException error) { RideLog.warning("C1Voice","system_voice_initialization_failed",error); }
        nextEngine();
    }
    private void nextEngine() {
        if (closed) return;
        if (initTimeout!=null) handler.removeCallbacks(initTimeout);
        while (!alternatives.isEmpty()) {
            String next=alternatives.remove();
            if (!attempted.contains(next)) { initialize(next); return; }
        }
        ++generation; loading=false; ready=false; pendingManual=false;
        if (tts!=null) { tts.shutdown(); tts=null; }
        status="未找到可用的离线中文音色，请检查系统语音设置"; notifyChanged();
    }
    private void say(String words,boolean replace) {
        say(words,replace,Long.MAX_VALUE);
    }
    private void say(String words,boolean replace,long deadline) {
        if (closed || !ready || (speaking() && !replace)) return;
        boolean preview=pendingPreview && PREVIEW.equals(words); pendingPreview=false;
        stopSpeech();
        if (natural!=null && !systemFallback && voiceChoice<3) {
            utterance="c1-"+(++sequence); lastSpeech=words; status="正在生成女声…";
            String id=utterance; int request=generation;
            Log.i("C1Voice","natural requested "+id+" sid="+(voiceChoice+3)+" speed="+(speedPercent/100f));
            natural.synthesize(words,voiceChoice+3,speedPercent/100f,preview,audioData -> {
                if (closed || request!=generation || !id.equals(utterance)) return;
                if (android.os.SystemClock.elapsedRealtime()>deadline) {
                    RideLog.event("C1Voice","utterance_expired "+id);
                    stopSpeech(); status="提醒已过时，已跳过本次语音"; notifyChanged(); return;
                }
                // Slow synthesis must not consume the playback timeout and cut off valid audio.
                handler.removeCallbacks(speechTimeout);
                handler.postDelayed(speechTimeout,60000);
                if (!acquireFocus()) return;
                status="正在播报…"; notifyChanged();
                natural.play(audioData,attributes,() -> started(request,id),failed -> finished(request,id,failed));
            },() -> finished(request,id,true));
            speechTimeout=() -> finished(request,id,true); handler.postDelayed(speechTimeout,60000);
            notifyChanged(); return;
        }
        if (tts==null) return;
        try {
            if (!acquireFocus()) return;
            utterance="c1-"+(++sequence); lastSpeech=words;
            status="正在播报…";
            Bundle params=new Bundle(); params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,1f);
            if (tts.speak(words,TextToSpeech.QUEUE_FLUSH,params,utterance)!=TextToSpeech.SUCCESS) {
                stopSpeech(); status="播报失败，请检查中文音色";
            } else {
                String id=utterance; int request=generation;
                speechTimeout=() -> finished(request,id,true); handler.postDelayed(speechTimeout,35000);
            }
        } catch (RuntimeException error) {
            stopSpeech(); status="播报失败，请检查系统语音设置";
        }
        notifyChanged();
    }
    private boolean acquireFocus() {
        if (audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            RideLog.event("C1Voice","audio_focus_denied");
            stopSpeech(); status="音频暂被占用，本次播报已跳过"; notifyChanged(); return false;
        }
        focusHeld=true; VideoDucking.set(true); return true;
    }
    private void started(int request,String id) {
        if (closed || generation!=request || !id.equals(utterance)) return;
        Log.i("C1Voice","utterance started "+id); notifyChanged();
    }
    private void finished(int request,String id,boolean failed) {
        if (closed || generation!=request || !id.equals(utterance)) return;
        stopSpeech(); status=failed ? "播报失败，请重试或切换系统离线中文" : readyStatus();
        Log.i("C1Voice",failed ? "utterance failed "+id : "utterance completed "+id); notifyChanged();
    }
    private void stopSpeech() {
        utterance=null; cueActive=false;
        if (speechTimeout!=null) handler.removeCallbacks(speechTimeout);
        if (tts!=null) tts.stop();
        if (natural!=null) natural.stop();
        VideoDucking.set(false);
        if (focusHeld) { audio.abandonAudioFocusRequest(focus); focusHeld=false; }
        if (ready) status=readyStatus();
    }
    private void notifyChanged() { if (!closed) changed.run(); }
    @Override public void close() {
        if (closed) return;
        closed=true; pendingManual=false; ++generation;
        handler.removeCallbacksAndMessages(null); stopSpeech();
        if (tts!=null) { tts.shutdown(); tts=null; }
        if (natural!=null) { natural.close(); natural=null; }
        ready=false;
    }
}
