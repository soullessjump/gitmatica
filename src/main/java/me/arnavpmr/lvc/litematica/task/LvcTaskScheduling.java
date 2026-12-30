package me.arnavpmr.lvc.litematica.task;

import java.util.function.Predicate;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.litematica.integration.task.GitmaticaTaskSchedulers;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import fi.dy.masa.litematica.scheduler.ITask;
import fi.dy.masa.litematica.scheduler.TaskScheduler;

public final class LvcTaskScheduling
{
    private LvcTaskScheduling()
    {
    }

    public static void scheduleForWorld(Level world, ITask task)
    {
        TaskScheduler scheduler = world instanceof ServerLevel ? TaskScheduler.getInstanceServer() : TaskScheduler.getInstanceClient();
        scheduler.scheduleTask(task, 1);
    }

    public static void cancel(LvcOperationHandle handle)
    {
        Predicate<ITask> matches = task -> task instanceof LvcTaskBase<?> lvcTask && lvcTask.handle().id().equals(handle.id());
        GitmaticaTaskSchedulers.removeTasksIf(TaskScheduler.getInstanceClient(), matches);
        GitmaticaTaskSchedulers.removeTasksIf(TaskScheduler.getInstanceServer(), matches);
    }

    public static void scheduleClient(ITask task)
    {
        TaskScheduler.getInstanceClient().scheduleTask(task, 1);
    }
}
