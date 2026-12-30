package me.arnavpmr.lvc.litematica.gui;

import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.Util;

// List widgets are rebuilt after the first click selects an entry, so the vanilla double-click flag cannot tell which entry was clicked twice.
public final class LvcDoubleClickTracker<T>
{
    private static final long WINDOW_MS = 250L;
    private static final double MAX_DISTANCE = 4.0;

    @Nullable private T lastTarget;
    private int lastButton = -1;
    private long lastTime;
    private double lastX;
    private double lastY;

    public boolean click(@Nullable T target, MouseButtonEvent click)
    {
        long now = Util.getMillis();
        boolean doubleClick = target != null &&
                Objects.equals(target, this.lastTarget) &&
                click.button() == this.lastButton &&
                now - this.lastTime <= WINDOW_MS &&
                Math.abs(click.x() - this.lastX) <= MAX_DISTANCE &&
                Math.abs(click.y() - this.lastY) <= MAX_DISTANCE;

        if (doubleClick)
        {
            this.reset();
            return true;
        }

        this.lastTarget = target;
        this.lastButton = click.button();
        this.lastTime = now;
        this.lastX = click.x();
        this.lastY = click.y();
        return false;
    }

    public void reset()
    {
        this.lastTarget = null;
        this.lastButton = -1;
    }
}
