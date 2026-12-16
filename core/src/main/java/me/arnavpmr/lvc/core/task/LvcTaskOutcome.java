package me.arnavpmr.lvc.core.task;

import java.util.Objects;
import java.util.concurrent.Executor;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.LvcDiagnostics;

public final class LvcTaskOutcome<T>
{
    private final LvcOperationHandle handle;
    private final LvcTaskCallbacks<T> callbacks;
    private final boolean releaseLockOnSuccess;
    private final LvcTaskEpoch taskEpoch;
    private boolean callbackDelivered;
    @Nullable private T result;
    @Nullable private Exception failure;
    private boolean succeeded;

    public LvcTaskOutcome(LvcOperationHandle handle, String displayName, LvcTaskCallbacks<T> callbacks,
                          boolean releaseLockOnSuccess)
    {
        this.handle = Objects.requireNonNull(handle, "handle");
        this.callbacks = Objects.requireNonNull(callbacks, "callbacks");
        this.releaseLockOnSuccess = releaseLockOnSuccess;
        this.taskEpoch = LvcTaskEpoch.capture();
        LvcDiagnostics.taskCreated(handle, Objects.requireNonNull(displayName, "displayName"));
    }

    public LvcOperationHandle handle()
    {
        return this.handle;
    }

    public boolean isCurrentWorld()
    {
        return this.taskEpoch.isCurrent();
    }

    public void succeed(T result, String taskName)
    {
        this.result = result;
        this.succeeded = true;
        LvcDiagnostics.taskCompleted(this.handle, taskName);
    }

    public void fail(Exception failure, String taskName)
    {
        this.failure = Objects.requireNonNull(failure, "failure");
        LvcDiagnostics.taskFailed(this.handle, taskName, this.failure);
    }

    public void deliver(Executor mainThread, String taskName)
    {
        if (this.callbackDelivered)
        {
            return;
        }

        this.callbackDelivered = true;
        boolean shouldRelease = !this.succeeded || this.releaseLockOnSuccess;
        mainThread.execute(() ->
        {
            if (!this.taskEpoch.isCurrent())
            {
                LvcDiagnostics.debug(this.handle, "suppressing stale task callback after world unload task={}", taskName);
                return;
            }

            if (shouldRelease)
            {
                LvcTaskRegistry.release(this.handle);
            }

            if (this.failure != null)
            {
                this.callbacks.failure().accept(this.failure);
            }
            else if (this.succeeded)
            {
                this.callbacks.success().accept(this.result);
            }
            else
            {
                this.callbacks.aborted().run();
                LvcDiagnostics.taskAborted(this.handle, taskName);
            }
        });
    }
}
