package me.arnavpmr.lvc.mc.task;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;

public final class LvcServerTickBudget
{
    private LvcServerTickBudget()
    {
    }

    public static long deadlineNanos(ServerLevel world, long maxTotalTickNanos)
    {
        long now = Util.getNanos();
        long vanillaTickTime = world.getServer().getTickTimesNanos()[world.getServer().getTickCount() % 100];
        return now + Math.max(0L, maxTotalTickNanos - vanillaTickTime);
    }
}
