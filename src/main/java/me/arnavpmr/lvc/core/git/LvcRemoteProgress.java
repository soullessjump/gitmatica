package me.arnavpmr.lvc.core.git;

import javax.annotation.Nullable;
import org.eclipse.jgit.lib.ProgressMonitor;

public final class LvcRemoteProgress implements ProgressMonitor
{
    private volatile Snapshot snapshot = new Snapshot(null, 0, 0);
    private volatile boolean cancelled;

    public Snapshot snapshot()
    {
        return this.snapshot;
    }

    public void cancel()
    {
        this.cancelled = true;
    }

    @Override
    public void start(int totalTasks)
    {
    }

    @Override
    public void beginTask(String title, int totalWork)
    {
        this.snapshot = new Snapshot(title, Math.max(0, totalWork), 0);
    }

    @Override
    public void update(int completed)
    {
        Snapshot current = this.snapshot;
        this.snapshot = new Snapshot(current.task(), current.total(), current.done() + completed);
    }

    @Override
    public void endTask()
    {
    }

    @Override
    public boolean isCancelled()
    {
        return this.cancelled || Thread.currentThread().isInterrupted();
    }

    @Override
    public void showDuration(boolean enabled)
    {
    }

    public record Snapshot(@Nullable String task, int total, int done)
    {
        public int percent()
        {
            return this.total > 0 ? Math.min(100, (int) (this.done * 100L / this.total)) : -1;
        }
    }
}
