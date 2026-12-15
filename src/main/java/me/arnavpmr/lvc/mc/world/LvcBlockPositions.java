package me.arnavpmr.lvc.mc.world;

import java.util.ArrayList;
import java.util.List;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import net.minecraft.core.BlockPos;

public final class LvcBlockPositions
{
    private LvcBlockPositions()
    {
    }

    public static BlockPos of(LvcIntPosition position)
    {
        return new BlockPos(position.x(), position.y(), position.z());
    }

    public static List<BlockPos> of(List<LvcIntPosition> positions)
    {
        List<BlockPos> blockPositions = new ArrayList<>(positions.size());

        for (LvcIntPosition position : positions)
        {
            blockPositions.add(of(position));
        }

        return blockPositions;
    }
}
