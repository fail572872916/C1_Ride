package cn.c1ride.app.core;

import java.util.function.BooleanSupplier;
import kotlin.jvm.functions.Function1;

/** The native SDK resolves invoke(float[]): Integer, rather than the erased lambda bridge. */
public final class VoiceCallback implements Function1<float[],Integer> {
    private final BooleanSupplier cancelled;
    public VoiceCallback(BooleanSupplier cancelled) { this.cancelled=cancelled; }
    @Override public Integer invoke(float[] samples) { return cancelled.getAsBoolean() ? 0 : 1; }
}
