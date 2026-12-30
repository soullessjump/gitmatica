package me.arnavpmr.lvc.litematica.integration.placement;

public interface GitmaticaPlacementDaemon
{
    void gitmatica$removeRebuildTasksFor(int chunkX, int chunkZ);

    void gitmatica$removeAllTasksFor(int chunkX, int chunkZ);
}
