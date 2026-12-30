package me.arnavpmr.lvc.mc.capture;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import me.arnavpmr.lvc.core.model.LvcBlockBox;
import me.arnavpmr.lvc.core.model.LvcChunkCoordinate;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;

public final class LvcWorldColumns
{
    private LvcWorldColumns()
    {
    }

    /** The world chunks that one project chunk reaches into. */
    public static List<ChunkPos> of(LvcChunkCoordinate coordinate, LvcPlacementFrame frame, int sizeX, int sizeY, int sizeZ)
    {
        LvcBlockBox box = frame.toWorld(LvcBlockBox.ofSize(
                new LvcIntPosition(coordinate.x() * sizeX, coordinate.y() * sizeY, coordinate.z() * sizeZ),
                new LvcIntPosition(sizeX, sizeY, sizeZ)));
        List<ChunkPos> columns = new ArrayList<>();

        for (int chunkX = SectionPos.blockToSectionCoord(box.min().x()); chunkX <= SectionPos.blockToSectionCoord(box.max().x()); chunkX++)
        {
            for (int chunkZ = SectionPos.blockToSectionCoord(box.min().z()); chunkZ <= SectionPos.blockToSectionCoord(box.max().z()); chunkZ++)
            {
                columns.add(new ChunkPos(chunkX, chunkZ));
            }
        }

        return columns;
    }
}
