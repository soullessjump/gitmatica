package me.arnavpmr.lvc.litematica.task;

import java.util.Objects;
import net.minecraft.client.Minecraft;
import fi.dy.masa.litematica.render.infohud.InfoHud;
import fi.dy.masa.litematica.scheduler.tasks.TaskBase;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.task.LvcTaskOutcome;

public abstract class LvcTaskBase<T> extends TaskBase implements LvcWorldTask
{
    private final LvcTaskOutcome<T> outcome;

    protected LvcTaskBase(LvcOperationHandle handle, String displayName, LvcTaskCallbacks<T> callbacks,
                          boolean releaseLockOnSuccess)
    {
        this.name = Objects.requireNonNull(displayName, "displayName");
        this.outcome = new LvcTaskOutcome<>(handle, displayName, callbacks, releaseLockOnSuccess);
        InfoHud.getInstance().addInfoHudRenderer(this, true);
    }

    protected LvcOperationHandle handle()
    {
        return this.outcome.handle();
    }

    @Override
    public boolean shouldRemove()
    {
        return !this.outcome.isCurrentWorld() || this.finished || super.shouldRemove();
    }

    protected boolean complete(T result)
    {
        this.outcome.succeed(result, this.name);
        this.finished = true;
        return true;
    }

    protected boolean fail(Exception failure)
    {
        this.outcome.fail(failure, this.name);
        this.finished = true;
        return true;
    }

    @Override
    public void stop()
    {
        try
        {
            this.outcome.deliver(Minecraft.getInstance(), this.name);
            super.stop();
        }
        finally
        {
            InfoHud.getInstance().removeInfoHudRenderer(this, false);
        }
    }
}
