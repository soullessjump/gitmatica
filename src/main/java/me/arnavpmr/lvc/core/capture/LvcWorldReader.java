package me.arnavpmr.lvc.core.capture;

import java.io.IOException;
import java.util.BitSet;
import java.util.List;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.storage.LvcTrackedInventoryReader;

public interface LvcWorldReader
{
    default boolean canReadAt(LvcIntPosition worldPos)
    {
        return true;
    }

    LvcTrackedInventoryReader trackedInventoryReader();

    String blockStateAt(LvcIntPosition worldPos) throws IOException;

    @Nullable
    default byte[] blockEntityNbtAt(LvcIntPosition worldPos) throws IOException
    {
        return null;
    }

    default List<LvcChunk.EntityRecord> entityRecordsInChunk(LvcChunkCoordinate coordinate, LvcIntPosition origin,
                                                             BitSet mask, int sizeX, int sizeY, int sizeZ) throws IOException
    {
        return List.of();
    }
}
