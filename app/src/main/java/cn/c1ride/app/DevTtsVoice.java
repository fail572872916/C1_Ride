package cn.c1ride.app;

import android.content.Context;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.Executor;

/**
 * Optional SpeechBroadcastKit 1.0.0 bridge. Reflection keeps builds without its
 * privately distributed AAR usable; only the upstream public API is accessed.
 * The RideService owns this shared engine, never individual Activity instances.
 */
final class DevTtsVoice implements AutoCloseable {
    interface Listener {
        void onStart();
        void onComplete();
        void onError();
    }

    private final Method setListener, removeListener, speak, stop, release;
    private final Class<?> listenerType;
    private final Executor callbacks;
    private String activeTag;
    private long sequence;
    private boolean closed;

    static DevTtsVoice open(Context context,Executor callbacks) throws ReflectiveOperationException {
        Class<?> api=Class.forName("speech.broadcast.SpeechBroadcast",true,context.getClassLoader());
        return new DevTtsVoice(context.getApplicationContext(),Context.class,api,callbacks);
    }

    // Separate API binding from Android so cancellation and queued callbacks can be tested on the JVM.
    DevTtsVoice(Object context,Class<?> contextType,Class<?> api,Executor callbacks)
            throws ReflectiveOperationException {
        this.callbacks=callbacks;
        listenerType=Class.forName(api.getName()+"$Listener",true,api.getClassLoader());
        setListener=api.getMethod("setListener",String.class,listenerType);
        removeListener=api.getMethod("removeListener",String.class);
        speak=api.getMethod("speak",String.class,String.class);
        stop=api.getMethod("stop");
        release=api.getMethod("release");
        try {
            api.getMethod("init",contextType).invoke(null,context);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            close();
            throw error;
        }
    }

    void speak(String words,Listener listener) throws ReflectiveOperationException {
        if (closed) throw new IllegalStateException("Voice engine closed");
        stop();
        String tag="c1ride-"+(++sequence);
        activeTag=tag;
        Object bridge=Proxy.newProxyInstance(listenerType.getClassLoader(),new Class<?>[]{listenerType},
            (proxy,method,args) -> {
                // SDKs may store proxies in collections; Object methods must return their declared types.
                if (method.getDeclaringClass()==Object.class) {
                    if (method.getName().equals("equals")) return proxy==args[0];
                    if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                    if (method.getName().equals("toString")) return "C1SpeechListener";
                }
                String event=method.getName();
                if (event.equals("onStart") || event.equals("onComplete") || event.equals("onError"))
                    callbacks.execute(() -> {
                        if (closed || !tag.equals(activeTag)) return;
                        if (event.equals("onStart")) listener.onStart();
                        else if (event.equals("onComplete")) listener.onComplete();
                        else listener.onError(); // Do not retain or log the SDK's error text.
                    });
                return null;
            });
        try {
            setListener.invoke(null,tag,bridge);
            speak.invoke(null,tag,words);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            stop();
            throw error;
        }
    }

    void stop() {
        String tag=activeTag;
        activeTag=null; // Invalidate callbacks before SDK stop can synchronously deliver one.
        if (tag==null) return;
        invokeQuietly(removeListener,tag);
        invokeQuietly(stop);
    }

    @Override public void close() {
        if (closed) return;
        stop();
        closed=true;
        invokeQuietly(release);
    }

    private void invokeQuietly(Method method,Object... args) {
        try { method.invoke(null,args); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            RideLog.warning("C1Voice","dev_tts_cleanup_failed",error);
        }
    }
}
