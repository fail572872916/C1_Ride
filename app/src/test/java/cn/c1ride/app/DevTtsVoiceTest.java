package cn.c1ride.app;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

public class DevTtsVoiceTest {
    private final ArrayDeque<Runnable> queue=new ArrayDeque<>();
    private final List<String> events=new ArrayList<>();
    private final DevTtsVoice.Listener listener=new DevTtsVoice.Listener() {
        @Override public void onStart() { events.add("start"); }
        @Override public void onComplete() { events.add("complete"); }
        @Override public void onError() { events.add("error"); }
    };

    @Before public void resetApi() { FakeApi.reset(); }

    private DevTtsVoice open(Executor executor) throws Exception {
        return new DevTtsVoice(new Object(),Object.class,FakeApi.class,executor);
    }

    private void drain() { while (!queue.isEmpty()) queue.remove().run(); }

    @Test public void bindsApiAndDispatchesOnSuppliedExecutor() throws Exception {
        try (DevTtsVoice voice=open(queue::add)) {
            assertNotNull(FakeApi.context);
            voice.speak("preview",listener);
            assertEquals("preview",FakeApi.text);
            FakeApi.lastListener.onStart();
            FakeApi.lastListener.onPause();
            FakeApi.lastListener.onResume();
            FakeApi.lastListener.onComplete();
            assertTrue(events.isEmpty());
            drain();
            assertEquals(List.of("start","complete"),events);
        }
    }

    @Test public void forwardsErrorWithoutSdkErrorText() throws Exception {
        try (DevTtsVoice voice=open(queue::add)) {
            voice.speak("preview",listener);
            FakeApi.lastListener.onError("SDK implementation detail");
            drain();
            assertEquals(List.of("error"),events);
        }
    }

    @Test public void cancelledRequestDropsAlreadyQueuedCallbacks() throws Exception {
        try (DevTtsVoice voice=open(queue::add)) {
            voice.speak("preview",listener);
            String tag=FakeApi.tag;
            FakeApi.lastListener.onStart();
            FakeApi.lastListener.onComplete();
            FakeApi.lastListener.onError("ignored");
            voice.stop();
            drain();
            assertTrue(events.isEmpty());
            assertFalse(FakeApi.listeners.containsKey(tag));
            assertEquals(List.of("remove","stop"),FakeApi.cleanup);
        }
    }

    @Test public void replacementIgnoresOldQueuedAndLateCallbacks() throws Exception {
        try (DevTtsVoice voice=open(queue::add)) {
            voice.speak("first",listener);
            String firstTag=FakeApi.tag;
            FakeApi.Listener old=FakeApi.lastListener;
            old.onStart();
            voice.speak("second",listener);
            assertNotEquals(firstTag,FakeApi.tag);
            old.onComplete();
            old.onError("ignored");
            FakeApi.lastListener.onStart();
            FakeApi.lastListener.onComplete();
            drain();
            assertEquals(List.of("start","complete"),events);
        }
    }

    @Test public void stopInvalidatesBeforeSdkSynchronousCompletion() throws Exception {
        try (DevTtsVoice voice=open(Runnable::run)) {
            voice.speak("preview",listener);
            FakeApi.completeOnStop=true;
            voice.stop();
            assertTrue(events.isEmpty());
        }
    }

    @Test public void failedSpeakRemovesListenerAndDiscardsItsCallbacks() throws Exception {
        try (DevTtsVoice voice=open(queue::add)) {
            FakeApi.failSpeak=true;
            try {
                voice.speak("preview",listener);
                fail("Expected the SDK failure");
            } catch (InvocationTargetException error) {
                assertTrue(error.getCause() instanceof IllegalStateException);
            }
            FakeApi.lastListener.onComplete();
            drain();
            assertTrue(events.isEmpty());
            assertTrue(FakeApi.listeners.isEmpty());
            assertEquals(List.of("remove","stop"),FakeApi.cleanup);
        }
    }

    @Test public void failedListenerRegistrationIsCleanedUp() throws Exception {
        try (DevTtsVoice voice=open(queue::add)) {
            FakeApi.failRegistration=true;
            try {
                voice.speak("preview",listener);
                fail("Expected registration failure");
            } catch (InvocationTargetException error) {
                assertTrue(error.getCause() instanceof IllegalStateException);
            }
            FakeApi.lastListener.onStart();
            drain();
            assertTrue(events.isEmpty());
            assertTrue(FakeApi.listeners.isEmpty());
        }
    }

    @Test public void closeReleasesOnceAndRejectsNewRequests() throws Exception {
        DevTtsVoice voice=open(queue::add);
        voice.speak("preview",listener);
        FakeApi.lastListener.onStart();
        voice.close();
        voice.close();
        drain();
        assertTrue(events.isEmpty());
        assertEquals(1,FakeApi.releases);
        assertTrue(FakeApi.listeners.isEmpty());
        try {
            voice.speak("after close",listener);
            fail("A closed engine must not accept speech");
        } catch (IllegalStateException expected) {
            assertTrue(FakeApi.listeners.isEmpty());
        }
    }

    @Test public void failedInitializationReleasesPartialEngine() throws Exception {
        FakeApi.failInit=true;
        try {
            open(queue::add);
            fail("Expected initialization failure");
        } catch (InvocationTargetException error) {
            assertTrue(error.getCause() instanceof IllegalStateException);
        }
        assertEquals(1,FakeApi.releases);
    }

    @Test public void proxySupportsIdentityMethodsUsedBySdkCollections() throws Exception {
        try (DevTtsVoice voice=open(queue::add)) {
            voice.speak("preview",listener);
            Object proxy=FakeApi.lastListener;
            assertEquals(proxy,proxy);
            assertNotEquals(proxy,new Object());
            assertEquals(System.identityHashCode(proxy),proxy.hashCode());
            assertEquals("C1SpeechListener",proxy.toString());
        }
    }

    /** Public API double only; no proprietary SDK classes or Android runtime required. */
    public static final class FakeApi {
        public interface Listener {
            void onStart();
            default void onPause() {}
            default void onResume() {}
            void onComplete();
            void onError(String message);
        }
        static final Map<String,Listener> listeners=new HashMap<>();
        static final List<String> cleanup=new ArrayList<>();
        static Object context;
        static String tag,text;
        static Listener lastListener;
        static boolean completeOnStop,failInit,failSpeak,failRegistration;
        static int releases;

        static void reset() {
            listeners.clear(); cleanup.clear(); context=null; tag=null; text=null; lastListener=null;
            completeOnStop=false; failInit=false; failSpeak=false; failRegistration=false; releases=0;
        }
        public static void init(Object value) {
            context=value;
            if (failInit) throw new IllegalStateException("init");
        }
        public static void setListener(String value,Listener listener) {
            lastListener=listener; listeners.put(value,listener);
            if (failRegistration) throw new IllegalStateException("listener");
        }
        public static void removeListener(String value) { cleanup.add("remove"); listeners.remove(value); }
        public static void speak(String value,String words) {
            tag=value; text=words;
            if (failSpeak) {
                lastListener.onStart(); // A callback may be queued before the invocation fails.
                throw new IllegalStateException("speak");
            }
        }
        public static void stop() {
            cleanup.add("stop");
            if (completeOnStop && lastListener!=null) lastListener.onComplete();
        }
        public static void release() { releases++; }
    }
}
