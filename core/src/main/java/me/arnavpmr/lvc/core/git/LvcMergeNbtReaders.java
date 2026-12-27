package me.arnavpmr.lvc.core.git;

import java.util.Objects;
import me.arnavpmr.lvc.core.storage.LvcTrackedInventoryReader;

public record LvcMergeNbtReaders(LvcEntityPositionReader entityPositions, LvcTrackedInventoryReader trackedInventory,
                                 LvcContainerNbt containers)
{
    public LvcMergeNbtReaders
    {
        Objects.requireNonNull(entityPositions, "entityPositions");
        Objects.requireNonNull(trackedInventory, "trackedInventory");
        Objects.requireNonNull(containers, "containers");
    }
}
