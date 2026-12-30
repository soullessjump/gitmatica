package me.arnavpmr.lvc.litematica.gui;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import javax.annotation.Nullable;

/** Applies the first value at once and then only the newest one per interval. */
public final class LvcCoalescedUpdate<T>
{
    private final long intervalMillis;
    private final LongSupplier clock;
    private final Consumer<T> action;
    private long lastApplied;
    private boolean appliedBefore;
    @Nullable private T pending;

    public LvcCoalescedUpdate(long intervalMillis, LongSupplier clock, Consumer<T> action)
    {
        this.intervalMillis = intervalMillis;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.action = Objects.requireNonNull(action, "action");
    }

    public void submit(T value)
    {
        this.pending = Objects.requireNonNull(value, "value");
        this.tick();
    }

    public void tick()
    {
        if (this.pending != null && (!this.appliedBefore || this.clock.getAsLong() - this.lastApplied >= this.intervalMillis))
        {
            this.flush();
        }
    }

    public void flush()
    {
        T value = this.pending;

        if (value == null)
        {
            return;
        }

        this.pending = null;
        this.action.accept(value);
        this.lastApplied = this.clock.getAsLong();
        this.appliedBefore = true;
    }

    public void cancel()
    {
        this.pending = null;
    }
}
