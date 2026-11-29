package cn.c1ride.app.core;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;
import static org.junit.Assert.*;

public class VoiceCallbackTest {
    @Test public void nativeSignatureExistsAndCancelledGenerationStops() throws Exception {
        AtomicLong generation=new AtomicLong(1);
        VoiceCallback callback=new VoiceCallback(() -> generation.get()!=1);
        Method nativeEntry=VoiceCallback.class.getMethod("invoke",float[].class);
        assertEquals(Integer.class,nativeEntry.getReturnType());
        assertEquals(1,nativeEntry.invoke(callback,new float[]{0.1f}));
        generation.incrementAndGet();
        assertEquals(0,nativeEntry.invoke(callback,new float[]{0.1f}));
    }
}
