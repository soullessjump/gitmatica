package me.arnavpmr.lvc.mc.nbt;

import java.io.IOException;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import me.arnavpmr.lvc.core.model.LvcTurn;
import me.arnavpmr.lvc.mc.world.LvcBlockTurns;

/** Almost every block entity keeps its direction in the block state; a moving piston keeps it in its data. */
public final class LvcBlockEntityTurns
{
    private static final String MOVING_PISTON = "minecraft:piston";

    private LvcBlockEntityTurns()
    {
    }

    public static CompoundTag toWorld(CompoundTag projectTag, LvcTurn turn) throws IOException
    {
        return turn(projectTag, turn, true);
    }

    public static CompoundTag toProject(CompoundTag worldTag, LvcTurn turn) throws IOException
    {
        return turn(worldTag, turn, false);
    }

    private static CompoundTag turn(CompoundTag tag, LvcTurn turn, boolean toWorld) throws IOException
    {
        if (turn.isNone() || !MOVING_PISTON.equals(tag.getStringOr("id", "")))
        {
            return tag;
        }

        CompoundTag turned = tag.copy();
        Direction facing = tag.read("facing", Direction.LEGACY_ID_CODEC).orElse(null);
        BlockState moved = tag.read("blockState", BlockState.CODEC).orElse(null);

        if (facing != null)
        {
            turned.store("facing", Direction.LEGACY_ID_CODEC,
                    toWorld ? LvcBlockTurns.toWorld(facing, turn) : LvcBlockTurns.toProject(facing, turn));
        }

        if (moved != null)
        {
            turned.store("blockState", BlockState.CODEC,
                    toWorld ? LvcBlockTurns.toWorld(moved, turn) : LvcBlockTurns.toProject(moved, turn));
        }

        return turned;
    }
}
