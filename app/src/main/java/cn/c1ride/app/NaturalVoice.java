package cn.c1ride.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig;
import cn.c1ride.app.core.VoiceCallback;
import cn.c1ride.app.core.VoiceCache;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** App-local Kokoro inference. Native access and track release are confined to one worker. */
final class NaturalVoice implements AutoCloseable {
    private static final String MODEL="kokoro-int8-multi-lang-v1_1/";
    private final Context context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicLong generation=new AtomicLong();
    private final Object trackLock=new Object();
    private AudioTrack activeTrack;
    private OfflineTts model;
    private final VoiceCache cache;
    private volatile boolean closed;

    NaturalVoice(Context c) {
        context=c.getApplicationContext();
        cache=new VoiceCache(new File(context.getCacheDir(),"voice-pcm"),32L*1024*1024);
    }

    void prepare(Consumer<Boolean> result) {
        worker.execute(() -> {
            boolean success=false;
            try {
                OfflineTtsConfig config=new OfflineTtsConfig();
                OfflineTtsKokoroModelConfig kokoro=config.getModel().getKokoro();
                kokoro.setModel(MODEL+"model.int8.onnx");
                kokoro.setVoices(MODEL+"voices.bin");
                kokoro.setTokens(MODEL+"tokens.txt");
                kokoro.setLexicon(MODEL+"lexicon-us-en.txt,"+MODEL+"lexicon-zh.txt");
                config.getModel().setNumThreads(Math.max(1,Math.min(4,Runtime.getRuntime().availableProcessors())));
                config.setRuleFsts(MODEL+"date-zh.fst,"+MODEL+"number-zh.fst,"+MODEL+"phone-zh.fst");
                model=new OfflineTts(context.getAssets(),config);
                success=model.numSpeakers()>5 && model.sampleRate()>0;
                Log.i("C1Voice","natural model ready speakers="+model.numSpeakers()+" sampleRate="+model.sampleRate());
            } catch (RuntimeException | LinkageError error) {
                RideLog.warning("C1Voice","natural_model_unavailable",error);
            }
            boolean ready=success;
            main.post(() -> { if (!closed) result.accept(ready); });
        });
    }

    void synthesize(String text,int speaker,float speed,boolean preview,
                    Consumer<GeneratedAudio> result,Runnable failed) {
        long request=generation.incrementAndGet();
        worker.execute(() -> {
            if (cancelled(request)) return;
            long began=android.os.SystemClock.elapsedRealtime();
            try {
                List<float[]> parts=new ArrayList<>(); int total=0,rate=0,hits=0;
                for (String sentence:VoiceCache.sentences(text)) {
                    if (cancelled(request)) return;
                    String key=cache.key(MODEL+"sherpa-2.0.2-sentences-v1",speaker,Math.round(speed*100),sentence);
                    VoiceCache.Clip clip=cache.read(key);
                    if (clip==null) {
                        GeneratedAudio generated=model.generateWithCallback(sentence,speaker,speed,
                            new VoiceCallback(() -> cancelled(request)));
                        if (cancelled(request)) return;
                        clip=new VoiceCache.Clip(generated.getSamples(),generated.getSampleRate());
                        try { cache.write(key,clip); }
                        catch (IOException error) { RideLog.warning("C1Voice","pcm_cache_unavailable",error); }
                    } else hits++;
                    if (rate!=0 && rate!=clip.rate) throw new IllegalStateException("Voice sample rate changed");
                    rate=clip.rate; total+=clip.samples.length; parts.add(clip.samples);
                }
                float[] merged=new float[total]; int offset=0;
                for (float[] part:parts) { System.arraycopy(part,0,merged,offset,part.length); offset+=part.length; }
                GeneratedAudio audio=new GeneratedAudio(merged,rate);
                if (cancelled(request)) return;
                if (audio.getSamples().length==0) throw new IllegalStateException("Empty voice output");
                // Only fixed, non-personal preview text is saved, only in debug builds, in private cache.
                if (preview && BuildConfig.DEBUG) {
                    boolean saved=audio.save(new File(context.getCacheDir(),"voice-preview.wav").getAbsolutePath());
                    Log.i("C1Voice","fixed preview cached="+saved);
                }
                Log.i("C1Voice","natural generated sid="+speaker+" speed="+speed+" samples="+audio.getSamples().length
                    +" cacheHits="+hits+" parts="+parts.size()+" synthesisMs="+(android.os.SystemClock.elapsedRealtime()-began));
                main.post(() -> { if (!cancelled(request)) result.accept(audio); });
            } catch (RuntimeException | LinkageError error) {
                RideLog.warning("C1Voice","natural_synthesis_failed",error);
                main.post(() -> { if (!cancelled(request)) failed.run(); });
            }
        });
    }

    /** Warm only fixed target phrases on the same worker; foreground speech cancels this work. */
    void warm(String[] words,int speaker,float speed) {
        long request=generation.get();
        worker.execute(() -> {
            if (cancelled(request) || model==null) return;
            long began=android.os.SystemClock.elapsedRealtime(); int generated=0;
            try {
                for (String text:words) for (String sentence:VoiceCache.sentences(text)) {
                    if (cancelled(request)) return;
                    String key=cache.key(MODEL+"sherpa-2.0.2-sentences-v1",speaker,Math.round(speed*100),sentence);
                    if (cache.read(key)!=null) continue;
                    GeneratedAudio clip=model.generateWithCallback(sentence,speaker,speed,new VoiceCallback(() -> cancelled(request)));
                    if (cancelled(request)) return;
                    cache.write(key,new VoiceCache.Clip(clip.getSamples(),clip.getSampleRate())); generated++;
                }
                Log.i("C1Voice","fixed cues warmed generated="+generated+" warmMs="+(android.os.SystemClock.elapsedRealtime()-began));
            } catch (IOException | RuntimeException | LinkageError error) { RideLog.warning("C1Voice","fixed_cue_warming_skipped",error); }
        });
    }

    void play(GeneratedAudio audio,AudioAttributes attributes,Runnable started,Consumer<Boolean> finished) {
        long request=generation.get();
        worker.execute(() -> {
            if (cancelled(request)) return;
            AudioTrack track=null;
            boolean failed=false;
            try {
                float[] samples=audio.getSamples();
                track=new AudioTrack.Builder().setAudioAttributes(attributes)
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(audio.getSampleRate())
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.length*4).build();
                synchronized (trackLock) {
                    if (cancelled(request)) return;
                    activeTrack=track;
                }
                // A MODE_STATIC track becomes INITIALIZED only after its first successful write.
                if (track.write(samples,0,samples.length,AudioTrack.WRITE_BLOCKING)!=samples.length
                        || track.getState()!=AudioTrack.STATE_INITIALIZED)
                    throw new IllegalStateException("Cannot load voice audio");
                synchronized (trackLock) {
                    if (cancelled(request)) return;
                    track.play();
                }
                main.post(() -> { if (!cancelled(request)) started.run(); });
                long deadline=android.os.SystemClock.elapsedRealtime()+samples.length*1000L/audio.getSampleRate()+3000;
                while (!cancelled(request) && track.getPlaybackHeadPosition()<samples.length) {
                    if (android.os.SystemClock.elapsedRealtime()>deadline) throw new IllegalStateException("Voice playback timed out");
                    Thread.sleep(20);
                }
            } catch (RuntimeException | InterruptedException error) {
                failed=true; RideLog.warning("C1Voice","natural_playback_failed",error);
            } finally {
                synchronized (trackLock) {
                    if (track!=null) track.release();
                    activeTrack=null;
                }
                boolean error=failed;
                main.post(() -> { if (!cancelled(request)) finished.accept(error); });
            }
        });
    }

    private boolean cancelled(long request) { return closed || generation.get()!=request; }
    void stop() {
        generation.incrementAndGet();
        synchronized (trackLock) {
            if (activeTrack!=null) try { activeTrack.pause(); activeTrack.flush(); }
            catch (IllegalStateException ignored) { /* Worker releases the track. */ }
        }
    }
    @Override public void close() {
        if (closed) return;
        closed=true; stop();
        worker.execute(() -> { if (model!=null) { model.release(); model=null; } });
        worker.shutdown();
    }
}
