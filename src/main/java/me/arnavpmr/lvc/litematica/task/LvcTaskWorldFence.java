package me.arnavpmr.lvc.litematica.task;

import me.arnavpmr.lvc.core.task.LvcTaskEpoch;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import javax.annotation.Nullable;
import fi.dy.masa.litematica.scheduler.TaskScheduler;
import fi.dy.masa.malilib.interfaces.ICompletionListener;
import me.arnavpmr.lvc.integration.litematica.task.GitmaticaTaskSchedulers;

public final class LvcTaskWorldFence
{
    private LvcTaskWorldFence()
    {
    }

    public static void abortActiveOperationForWorldUnload()
    {
        LvcTaskRegistry.abortActiveOperationForWorldUnload(LvcTaskWorldFence::removeScheduledTasks);
    }

    private static void removeScheduledTasks()
    {
        try
        {
            GitmaticaTaskSchedulers.removeTasksIf(TaskScheduler.getInstanceClient(), LvcTaskWorldFence::isLvcTask);
        }
        finally
        {
            GitmaticaTaskSchedulers.removeTasksIf(TaskScheduler.getInstanceServer(), LvcTaskWorldFence::isLvcTask);
        }
    }

    private static boolean isLvcTask(Object task)
    {
        return task instanceof LvcWorldTask;
    }

    @Nullable
    static ICompletionListener guard(LvcTaskEpoch epoch, @Nullable ICompletionListener listener)
    {
        if (listener == null)
        {
            return null;
        }

        return new ICompletionListener()
        {
            @Override
            public void onTaskCompleted()
            {
                if (epoch.isCurrent())
                {
                    listener.onTaskCompleted();
                }
            }

            @Override
            public void onTaskAborted()
            {
                if (epoch.isCurrent())
                {
                    listener.onTaskAborted();
                }
            }
        };
    }
}
